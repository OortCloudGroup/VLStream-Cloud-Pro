package com.ruoyi.vlstream.pro.iot.codec;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import org.springframework.stereotype.Service;
import java.io.*;
import java.math.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import javax.script.ScriptEngine;
import jdk.nashorn.api.scripting.ClassFilter;
import jdk.nashorn.api.scripting.NashornScriptEngineFactory;

@Service
public class IotSandboxCodecRunner {
    static final int MAX_INPUT = 16384;
    private static final Pattern LUA_HINT = Pattern.compile(
            "(?m)^\\s*(?:--|local\\s)|\\b(?:function\\s+(?:decode|encode)\\s*\\(|then\\b|end\\b|bit\\.|json\\.|string\\.|tonumber\\s*\\()|\\breturn\\s*\\{\\s*[A-Za-z_]\\w*\\s*=(?!=)");
    private static final Pattern JS_HINT = Pattern.compile(
            "function\\s+\\w+\\s*\\([^)]*\\)\\s*\\{|\\b(?:var|const|let)\\b|=>");
    private static final Pattern UNSAFE = Pattern.compile("(?i)\\b(?:os|io|debug|package)\\s*\\.|\\b(?:require|dofile|loadfile|loadstring|_G)\\b|\\.(?:so|dll)\\b");
    private final IotSecurityGuard guard;

    public IotSandboxCodecRunner(IotSecurityGuard guard) { this.guard = guard; }

    public CodecExecutionResult execute(String type, String script, byte[] bytes) { return execute(type, script, bytes, null); }
    public CodecExecutionResult execute(String type, String script, byte[] bytes, String text) { return execute(type, script, null, bytes, text); }
    public CodecExecutionResult execute(String type, String script, String mappingJson, byte[] rawBytes, String rawText) {
        return execute(type, script, mappingJson, rawBytes, rawText, "DECODE");
    }
    public CodecExecutionResult execute(String type, String script, String mappingJson, byte[] rawBytes, String rawText, String direction) {
        long start = System.nanoTime();
        CodecExecutionResult result = new CodecExecutionResult();
        String codec = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        String dir = direction == null ? "DECODE" : direction.trim().toUpperCase(Locale.ROOT);
        boolean isEncode = "ENCODE".equals(dir) || "DOWNLINK".equals(dir);
        result.setCodecType(codec);
        try {
            require((script == null || script.length() <= MAX_INPUT) && (mappingJson == null || mappingJson.length() <= MAX_INPUT)
                    && (rawText == null || rawText.length() <= MAX_INPUT), "Codec input too large");
            byte[] bytes = rawBytes != null ? rawBytes : rawText == null ? new byte[0] : rawText.getBytes(StandardCharsets.UTF_8);
            require(bytes.length <= MAX_INPUT, "Payload too large");
            String hex = hex(bytes), text = rawText == null ? new String(bytes, StandardCharsets.UTF_8) : rawText;
            result.setRawHex(hex);
            guard.validateCodecDefinition(codec, "inline", script);
            String definition = script == null ? "" : script.trim();
            if (mappingJson != null) {
                guard.validateCodecDefinition(codec, "inline", mappingJson);
                boundedJson(mappingJson);
            }
            JSONObject mapping = mappingJson == null || mappingJson.trim().isEmpty() ? new JSONObject() : JSONUtil.parseObj(mappingJson);
            Map<String,Object> parsed;
            switch (codec) {
                case "PROTO_TAG": case "TAG_RULE": {
                    IotCodecLuaCompiler.CompiledCodec compiled = IotCodecLuaCompiler.compileTagRule(definition, mappingJson);
                    result.setCompiledLua(compiled.getLuaScript());
                    result.setExecutionEngine("LUA");
                    parsed = IotLuaSandboxEngine.decode(compiled.getLuaScript(), hex, text, bytes);
                    result.getMatchedTokens().addAll(compiled.getMatchedTokens());
                    break;
                }
                case "JSONPATH": {
                    boundedJson(text);
                    IotCodecLuaCompiler.CompiledCodec compiled = IotCodecLuaCompiler.compileJsonPath(definition, mappingJson);
                    result.setCompiledLua(compiled.getLuaScript());
                    result.setExecutionEngine("LUA");
                    parsed = IotLuaSandboxEngine.decode(compiled.getLuaScript(), hex, text, bytes);
                    break;
                }
                case "LUA": case "LUA_SCRIPT": case "SANDBOX_SCRIPT":
                    require(!UNSAFE.matcher(definition).find(), "Forbidden codec API or native library");
                    boolean useLua = isLuaScript(codec, definition);
                    result.setExecutionEngine(useLua ? "LUA" : "JS");
                    if (isEncode) {
                        require(useLua, "当前下行编码试跑仅支持 Lua 沙箱脚本");
                        boundedJson(text);
                        Map<String, Object> cmd = text.trim().isEmpty()
                                ? Collections.<String, Object>emptyMap()
                                : JSONUtil.parseObj(text);
                        result.setCompiledLua(definition);
                        IotLuaSandboxEngine.EncodeResult encoded = IotLuaSandboxEngine.encode(definition, cmd);
                        result.setEncodedHex(encoded.getEncodedHex());
                        result.setEncodedText(encoded.getEncodedText());
                        Map<String, Object> summary = new LinkedHashMap<String, Object>();
                        summary.put("byteLength", encoded.getByteLength());
                        summary.put("encodedHex", encoded.getEncodedHex());
                        if (encoded.getEncodedText() != null) {
                            summary.put("encodedText", encoded.getEncodedText());
                        }
                        parsed = summary;
                    } else {
                        if (useLua) {
                            result.setCompiledLua(definition);
                            parsed = IotLuaSandboxEngine.decode(definition, hex, text, bytes);
                        } else {
                            parsed = javascript(definition, hex, text, bytes);
                        }
                    }
                    break;
                default: throw new IllegalArgumentException("Unsupported codec: " + codec);
            }
            result.setParsedProperties(parsed);
            result.setSuccess(true);
        } catch (Exception failure) {
            result.setError(failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        } finally { result.setElapsedMs(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)); }
        return result;
    }

    public static boolean isLuaScript(String codec, String definition) {
        if ("LUA".equals(codec) || "LUA_SCRIPT".equals(codec)) {
            return true;
        }
        if (JS_HINT.matcher(definition).find()) {
            return false;
        }
        return LUA_HINT.matcher(definition).find();
    }

    static byte[] unhex(String value) {
        String digits = value.replaceAll("\\s+", "");
        require(digits.length() % 2 == 0 && digits.matches("[a-fA-F0-9]*"), "Invalid HEX payload");
        byte[] bytes = new byte[digits.length()/2];
        for (int pos = 0; pos < bytes.length; pos++) bytes[pos] = (byte)Integer.parseInt(digits.substring(pos*2, pos*2+2), 16);
        return bytes;
    }
    private static String hex(byte[] data) {
        char[] alphabet = "0123456789ABCDEF".toCharArray(), chars = new char[data.length * 2];
        for (int pos = 0; pos < data.length; pos++) { chars[pos*2] = alphabet[(data[pos] & 255) >>> 4]; chars[pos*2+1] = alphabet[data[pos] & 15]; }
        return new String(chars);
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalArgumentException(message); }

    private static final class Tags {
        private static final Pattern TOKEN = Pattern.compile("\\[((?:[A-Z]+\\[\\d+\\](?:\\|[A-Z]+)?)|(?:[^\\[\\]]+))\\]");
        private static final Pattern FIXED = Pattern.compile("(SN|D|DE|DEC|DSF)\\[(\\d{1,5})\\](?:\\|([A-Z]+))?");
        final byte[] bytes;
        final JSONObject mapping;
        final List<String> matched;
        final Map<String,Object> fields = new LinkedHashMap<>();
        int pos, field;
        byte[] separator;
        Tags(byte[] bytes, JSONObject mapping, List<String> matched) { this.bytes = bytes; this.mapping = mapping; this.matched = matched; }

        Map<String,Object> decode(String rule) {
            List<String> tokens = new ArrayList<>();
            Matcher matcher = TOKEN.matcher(rule);
            int end = 0;
            while (matcher.find()) {
                require(rule.substring(end, matcher.start()).trim().isEmpty() && tokens.size() < 256, "Invalid tag rule");
                tokens.add(matcher.group(1)); end = matcher.end();
            }
            require(!tokens.isEmpty() && rule.substring(end).trim().isEmpty(), "Invalid tag rule");
            for (int index = 0; index < tokens.size(); index++) {
                String token = tokens.get(index), next = index+1 < tokens.size() ? tokens.get(index+1) : "";
                if (isLiteral(token) || token.equals("S?")) {
                    byte[] value = token.equals("S?") ? auto(pos) : literal(token);
                    require(starts(pos, value), "Mismatch: [" + token + "]");
                    if (token.startsWith("S")) separator = value;
                    pos += value.length;
                } else if (token.equals("CRC16") || token.equals("CRC8")) {
                    boolean modbus = token.equals("CRC16");
                    int crc = modbus ? 0xffff : 0;
                    for (int offset = 0; offset < pos; offset++) {
                        crc ^= bytes[offset] & 255;
                        for (int bit = 0; bit < 8; bit++) crc = modbus ? ((crc >>> 1) ^ ((crc & 1) == 0 ? 0 : 0xa001))
                                : (((crc << 1) ^ ((crc & 128) == 0 ? 0 : 7)) & 255);
                    }
                    require(pos + (modbus ? 2 : 1) <= bytes.length && (bytes[pos] & 255) == (crc & 255)
                        && (!modbus || (bytes[pos+1] & 255) == (crc >>> 8)), token + " 校验失败");
                    pos += modbus ? 2 : 1;
                } else if (token.equals("D?") || token.equals("STR?") || token.equals("GPS")) {
                    variable(token, next);
                } else { fixed(token); }
                matched.add("[" + token + "]");
            }
            require(pos == bytes.length, "Unconsumed payload bytes");
            return fields;
        }
        boolean isLiteral(String token) { return token.matches("(?s)(?:H|HE|S|SE|T|TE):.*"); }
        byte[] literal(String token) {
            int colon = token.indexOf(':');
            byte[] value = token.substring(0, colon).endsWith("E") ? unhex(token.substring(colon+1)) : token.substring(colon+1).getBytes(StandardCharsets.US_ASCII);
            require(value.length > 0, "Empty literal tag"); return value;
        }
        boolean starts(int offset, byte[] delimiter) {
            if (offset + delimiter.length > bytes.length) return false;
            for (int index = 0; index < delimiter.length; index++) if (bytes[offset+index] != delimiter[index]) return false;
            return true;
        }
        boolean isAuto(int offset) { return offset < bytes.length && ",;\t ".indexOf(bytes[offset]) >= 0; }
        byte[] auto(int offset) { require(isAuto(offset), "Expected ASCII separator"); return new byte[]{bytes[offset]}; }
        void variable(String token, String next) {
            int stop = bytes.length;
            if (next.startsWith("CRC")) stop -= next.equals("CRC16") ? 2 : 1;
            else if (isLiteral(next) || next.equals("S?")) {
                byte[] delimiter = next.equals("S?") ? null : literal(next);
                stop = pos;
                while (stop < bytes.length && !(delimiter == null ? isAuto(stop) : starts(stop, delimiter))) stop++;
                require(stop < bytes.length, "Missing delimiter [" + next + "]");
            } else require(next.isEmpty(), "Variable-width tag needs delimiter");
            require(stop >= pos, "Truncated frame");
            if (token.equals("GPS")) {
                String[] coordinates = new String(bytes,pos,stop-pos,StandardCharsets.US_ASCII).split(",", -1);
                require(coordinates.length == 2 || coordinates.length == 4, "GPS requires lat,lon or lat,N/S,lon,E/W");
                Map<String,Object> gps = new LinkedHashMap<>();
                if (coordinates.length == 2) {
                    gps.put("lat", new BigDecimal(coordinates[0].trim()));
                    gps.put("lon", new BigDecimal(coordinates[1].trim()));
                } else {
                    BigDecimal lat = new BigDecimal(coordinates[0].trim());
                    String ns = coordinates[1].trim().toUpperCase(Locale.ROOT);
                    BigDecimal lon = new BigDecimal(coordinates[2].trim());
                    String ew = coordinates[3].trim().toUpperCase(Locale.ROOT);
                    require(("N".equals(ns) || "S".equals(ns)) && ("E".equals(ew) || "W".equals(ew)), "GPS hemisphere must be N/S and E/W");
                    if ("S".equals(ns)) lat = lat.negate();
                    if ("W".equals(ew)) lon = lon.negate();
                    gps.put("lat", lat);
                    gps.put("lon", lon);
                }
                put(gps);
            } else {
                boolean repeated = separator != null && !next.startsWith("S");
                int start = pos;
                for (int at = pos; at <= stop; at++) {
                    if (at == stop || (repeated && at + separator.length <= stop && starts(at,separator))) {
                        String item = new String(bytes,start,at-start,StandardCharsets.UTF_8);
                        put(token.equals("STR?") ? item : new BigDecimal(item.trim()));
                        if (at < stop) { at += separator.length-1; start = at+1; }
                    }
                }
            }
            pos = stop;
        }
        void fixed(String token) {
            Matcher matcher = FIXED.matcher(token);
            require(matcher.matches(), "Unknown tag: " + token);
            String kind = matcher.group(1), order = matcher.group(3);
            int width = Integer.parseInt(matcher.group(2));
            require(width > 0 && pos + width <= bytes.length, "Truncated tag: " + token);
            if (kind.equals("SN")) { pos += width; return; }
            require(width <= 8, "Integer width must be 1..8");
            byte[] data = Arrays.copyOfRange(bytes, pos, pos+width); pos += width;
            if (order != null) {
                String forward = "ABCDEFGH".substring(0, width), reverse = new StringBuilder(forward).reverse().toString();
                if (order.equals(forward)) {
                    // keep natural big-endian order
                } else if (order.equals(reverse)) {
                    for (int index = 0; index < width; index++) data[index] = bytes[pos - index - 1];
                } else if (width == 4 && "BADC".equals(order)) {
                    data = new byte[]{data[1], data[0], data[3], data[2]};
                } else if (width == 4 && "CDAB".equals(order)) {
                    data = new byte[]{data[2], data[3], data[0], data[1]};
                } else {
                    require(false, "Invalid byte order: " + order);
                }
            }
            if (kind.equals("DSF")) { require(width == 4, "DSF requires four bytes"); put(ByteBuffer.wrap(data).getFloat()); }
            else put(kind.equals("D") ? new BigInteger(data) : new BigInteger(1,data));
        }
        void put(Object value) {
            String key = "field" + field++;
            Object alias = mapping.get(key);
            if (alias instanceof JSONObject) {
                JSONObject spec = (JSONObject)alias;
                key = spec.getStr("identifier", key);
                if (spec.containsKey("scale")) { require(value instanceof Number, "Scale requires number"); value = new BigDecimal(value.toString()).multiply(spec.getBigDecimal("scale")); }
            } else if (alias instanceof String) key = (String)alias;
            require(!key.isEmpty() && !fields.containsKey(key), "Duplicate or empty field alias"); fields.put(key,value);
        }
    }

    private static final class Lua {
        private static final Pattern LEX = Pattern.compile("\\s+|--[^\\r\\n]*|[A-Za-z_]\\w*|(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)|[\\[\\]{}()=,+*/;.-]");
        final List<String> tokens = new ArrayList<>();
        final Map<String,Object> variables = new HashMap<>();
        final String hex;
        final byte[] bytes;
        int pos, depth;
        Lua(String source, String hex, byte[] bytes) {
            this.hex = hex; this.bytes = bytes;
            Matcher matcher = LEX.matcher(source);
            int index = 0;
            while (matcher.find()) {
                require(matcher.start() == index && tokens.size() < 2048, "Invalid Lua syntax");
                index = matcher.end(); String token = matcher.group();
                if (!token.trim().isEmpty() && !token.startsWith("--")) tokens.add(token);
            }
            require(index == source.length(), "Invalid Lua syntax");
        }
        String peek() { return pos < tokens.size() ? tokens.get(pos) : ""; }
        boolean take(String token) { if (!peek().equals(token)) return false; pos++; return true; }
        void expect(String token) { require(take(token), "Lua: expected " + token); }
        String name() { String key = peek(); require(key.matches("[A-Za-z_]\\w*"), "Lua: expected identifier"); pos++; return key; }
        Map<String,Object> decode() {
            while (!take("return")) {
                take("local"); String key = name(); expect("="); variables.put(key, expression()); take(";");
            }
            expect("{"); Map<String,Object> result = new LinkedHashMap<>();
            while (!take("}")) {
                String key = name(); expect("="); result.put(key,expression());
                if (!take(",") && !take(";")) { expect("}"); break; }
            }
            take(";"); require(pos == tokens.size(), "Lua: unexpected trailing code"); return result;
        }
        Object expression() {
            Object value = product();
            while (peek().equals("+") || peek().equals("-")) { String op = tokens.get(pos++); double rhs = number(product()); value = finite(number(value) + (op.equals("+") ? rhs : -rhs)); }
            return value;
        }
        Object product() {
            Object value = atom();
            while (peek().equals("*") || peek().equals("/")) { String op = tokens.get(pos++); double rhs = number(atom()); value = finite(op.equals("*") ? number(value)*rhs : number(value)/rhs); }
            return value;
        }
        double finite(double value) { require(Double.isFinite(value), "Lua: non-finite number"); return value; }
        double number(Object value) { return finite(Double.parseDouble(value.toString())); }
        int integer(Object value) { double number = number(value); require(number == (int)number, "Lua: expected integer"); return (int)number; }
        int luaIndex(int value) { return value < 0 ? hex.length()+value+1 : value; }
        Object atom() {
            require(++depth <= 48, "Lua expression too deep");
            try {
                if (take("-")) return -number(atom());
                if (take("(")) { Object value = expression(); expect(")"); return value; }
                if (take("bytes")) { expect("["); int index = integer(expression()); expect("]"); require(index >= 1 && index <= bytes.length, "Lua: byte index out of range"); return bytes[index-1]&255; }
                if (take("string")) {
                    expect("."); expect("sub"); expect("("); expect("hex"); expect(","); int first = Math.max(1,luaIndex(integer(expression())));
                    int last = take(",") ? Math.min(hex.length(),luaIndex(integer(expression()))) : hex.length(); expect(")");
                    return last < first ? "" : hex.substring(first-1,last);
                }
                if (take("tonumber")) {
                    expect("("); Object value = expression();
                    if (take(",")) { int radix = integer(expression()); require(radix >= 2 && radix <= 36, "Invalid radix"); expect(")"); return Long.parseLong(value.toString(),radix); }
                    expect(")"); return number(value);
                }
                String token = peek();
                if (token.matches("[0-9.]+")) { pos++; return number(token); }
                if (take("hex")) return hex;
                String key = name(); require(variables.containsKey(key), "Unknown Lua variable: " + key); return variables.get(key);
            } finally { depth--; }
        }
    }

    private static final Semaphore WORKERS = new Semaphore(4);
    private static Map<String,Object> javascript(String script, String hex, String text, byte[] bytes) throws Exception {
        require(WORKERS.tryAcquire(), "Codec workers busy");
        ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "iot-codec-worker"); thread.setDaemon(true); return thread;
        });
        Process process = null;
        try {
            List<String> command = new ArrayList<>(Arrays.asList(new File(System.getProperty("java.home"), "bin/java").getPath(),
                "-Xms8m", "-Xmx48m", "-XX:MaxMetaspaceSize=64m", "-XX:+DisableAttachMechanism", "-XX:-UsePerfData", "-XX:TieredStopAtLevel=1"));
            java.net.URL location = JsWorker.class.getProtectionDomain().getCodeSource().getLocation();
            if ("file".equals(location.getProtocol())) {
                Collections.addAll(command, "-cp", new File(location.toURI()).getPath(), JsWorker.class.getName());
            } else {
                String archive = location.toExternalForm().replaceFirst("^jar:", "").split("!",2)[0];
                Collections.addAll(command, "-Dloader.main=" + JsWorker.class.getName(), "-cp", new File(new java.net.URI(archive)).getPath(),
                    "org.springframework.boot.loader.PropertiesLauncher");
            }
            ProcessBuilder builder = new ProcessBuilder(command);
            String systemRoot = System.getenv("SystemRoot"); builder.environment().clear();
            if (systemRoot != null) builder.environment().put("SystemRoot", systemRoot);
            process = builder.start();
            final Process child = process;
            DataInputStream input = new DataInputStream(child.getInputStream());
            Future<Integer> startup = executor.submit(() -> input.read());
            require(startup.get(5, TimeUnit.SECONDS) == 1, "Nashorn worker failed to initialize");
            Future<String> future = executor.submit(() -> {
                try (DataOutputStream output = new DataOutputStream(child.getOutputStream())) {
                    output.writeUTF(script); output.writeUTF(hex); output.writeUTF(text); output.writeInt(bytes.length); output.write(bytes);
                }
                if (!input.readBoolean()) throw new IllegalArgumentException(input.readUTF());
                return input.readUTF();
            });
            String json;
            try { json = future.get(500, TimeUnit.MILLISECONDS); }
            catch (TimeoutException timeout) { future.cancel(true); throw new IllegalArgumentException("Codec execution timed out (500ms)"); }
            catch (ExecutionException failure) { throw new IllegalArgumentException(failure.getCause().getMessage()); }
            boundedJson(json);
            return JSONUtil.parseObj(json);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt(); throw new IllegalStateException("Codec execution interrupted");
        } finally {
            if (process != null) process.destroyForcibly();
            executor.shutdownNow(); WORKERS.release();
        }
    }

    static void boundedJson(String json) {
        int depth = 0; boolean quoted = false;
        for (int index=0; index<json.length(); index++) {
            char ch = json.charAt(index);
            if (quoted && ch == '\\') { index++; continue; }
            if (ch == '"') quoted = !quoted;
            if (!quoted && (ch == '[' || ch == '{')) require(++depth <= 48, "JSON nesting too deep");
            if (!quoted && (ch == ']' || ch == '}')) depth--;
        }
    }

    public static final class JsWorker {
        private static ScriptEngine engine() {
            NashornScriptEngineFactory factory = new NashornScriptEngineFactory();
            ClassFilter denyAll = name -> false;
            try { return factory.getScriptEngine(new String[]{"--no-java", "--no-syntax-extensions"}, JsWorker.class.getClassLoader(), denyAll); }
            catch (IllegalArgumentException unavailable) { return factory.getScriptEngine(denyAll); }
        }

        public static void main(String[] args) throws Exception {
            ScriptEngine engine = engine();
            engine.eval("['load','loadWithNewGlobal','exit','quit','print','echo','readLine','readFully','Java','Packages','JavaImporter',"
                + "'java','javax','javafx','com','org','edu','context','engine'].forEach(function(key){"
                + "Object.defineProperty(this,key,{value:undefined,writable:false,configurable:false}); },this)");
            DataInputStream input = new DataInputStream(System.in);
            DataOutputStream output = new DataOutputStream(System.out);
            System.setSecurityManager(new SecurityManager());
            output.write(1); output.flush();
            try {
                String script = input.readUTF(); engine.put("hex", input.readUTF()); engine.put("text", input.readUTF());
                int count = input.readInt(); int[] bytes = new int[count];
                for (int index=0; index<count; index++) bytes[index] = input.readUnsignedByte();
                engine.eval("var bytes=" + Arrays.toString(bytes));
                String source = script.trim();
                Object value = engine.eval(source.startsWith("{") ? "(" + source + ")" : source);
                engine.put("__codecValue", value);
                Object result = engine.eval("(function(v){if (!v || typeof v !== 'object' || Array.isArray(v)) throw Error('Expected codec result object');"
                    + "return JSON.stringify(v);})(typeof decode==='function' ? decode(hex,text,bytes) : __codecValue)");
                if (!(result instanceof String) || ((String)result).length() > 16000) throw new IllegalArgumentException("Invalid or oversized JS result");
                output.writeBoolean(true); output.writeUTF((String)result);
            } catch (Throwable rejected) {
                output.writeBoolean(false); output.writeUTF("JavaScript rejected: " + rejected.getClass().getSimpleName());
            }
            output.flush();
        }
    }
}
