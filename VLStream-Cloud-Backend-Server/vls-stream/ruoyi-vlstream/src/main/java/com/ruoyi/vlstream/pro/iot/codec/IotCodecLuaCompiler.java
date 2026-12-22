package com.ruoyi.vlstream.pro.iot.codec;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles legacy TAG_RULE / PROTO_TAG and JSONPATH definitions into readable, safe Lua scripts
 * executed exclusively by {@link IotLuaSandboxEngine}.
 */
public final class IotCodecLuaCompiler {

    private static final Pattern TOKEN = Pattern.compile("\\[((?:[A-Z]+\\[\\d+\\](?:\\|[A-Z]+)?)|(?:[^\\[\\]]+))\\]");
    private static final Pattern FIXED = Pattern.compile("(SN|D|DE|DEC|DSF)\\[(\\d{1,5})\\](?:\\|([A-Z]+))?");
    private static final Pattern JSON_PATH = Pattern.compile("[A-Za-z0-9_-]+(?:\\[\\d{1,6}\\]|\\.[A-Za-z0-9_-]+)*");

    private IotCodecLuaCompiler() {
    }

    public static final class CompiledCodec {
        private final String luaScript;
        private final List<String> matchedTokens;

        public CompiledCodec(String luaScript, List<String> matchedTokens) {
            this.luaScript = luaScript;
            this.matchedTokens = matchedTokens;
        }

        public String getLuaScript() {
            return luaScript;
        }

        public List<String> getMatchedTokens() {
            return matchedTokens;
        }
    }

    public static CompiledCodec compileTagRule(String rule, String mappingJson) {
        String safeRule = rule == null ? "" : rule.trim();
        JSONObject mapping = parseMapping(mappingJson);
        List<String> tokens = new ArrayList<String>();
        List<String> matchedTokens = new ArrayList<String>();
        Matcher matcher = TOKEN.matcher(safeRule);
        int end = 0;
        while (matcher.find()) {
            require(safeRule.substring(end, matcher.start()).trim().isEmpty() && tokens.size() < 256, "Invalid tag rule");
            tokens.add(matcher.group(1));
            end = matcher.end();
        }
        require(!tokens.isEmpty() && safeRule.substring(end).trim().isEmpty(), "Invalid tag rule");

        StringBuilder sb = new StringBuilder();
        sb.append("-- 协议标签自动编译为 Lua 脚本\n");
        sb.append("-- 协议标签规则: ").append(safeRule.replace('\n', ' ').replace('\r', ' ')).append('\n');
        sb.append("function decode(hex, text, bytes)\n");
        sb.append("  local pos = 1\n");
        sb.append("  local sep = nil\n");
        sb.append("  local fields = {}\n");
        sb.append("  local fieldIdx = 0\n");
        sb.append("  local mapping = ").append(emitLuaMappingTable(mapping)).append('\n');
        sb.append("  local function putField(val)\n");
        sb.append("    local key = 'field' .. tostring(fieldIdx)\n");
        sb.append("    fieldIdx = fieldIdx + 1\n");
        sb.append("    local spec = mapping[key]\n");
        sb.append("    if type(spec) == 'table' then\n");
        sb.append("      if spec.identifier ~= nil then key = spec.identifier end\n");
        sb.append("      if spec.scale ~= nil then val = bit.mulScale(val, spec.scale) end\n");
        sb.append("    elseif type(spec) == 'string' then\n");
        sb.append("      key = spec\n");
        sb.append("    end\n");
        sb.append("    if key == '' or fields[key] ~= nil then error('Duplicate or empty field alias') end\n");
        sb.append("    fields[key] = val\n");
        sb.append("  end\n");

        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index);
            String next = index + 1 < tokens.size() ? tokens.get(index + 1) : "";
            matchedTokens.add("[" + token + "]");

            if (isLiteral(token)) {
                byte[] litBytes = literalBytes(token);
                String litExpr = emitByteTable(litBytes);
                sb.append("  local lit_").append(index).append(" = ").append(litExpr).append('\n');
                sb.append("  if not bit.bytesMatch(bytes, pos, lit_").append(index).append(") then error(")
                        .append(luaString("Mismatch: [" + token + "]")).append(") end\n");
                if (token.startsWith("S")) {
                    sb.append("  sep = lit_").append(index).append('\n');
                }
                sb.append("  pos = pos + ").append(litBytes.length).append('\n');
            } else if ("S?".equals(token)) {
                sb.append("  if pos > #bytes or not bit.isAutoSep(bytes[pos]) then error('Expected ASCII separator') end\n");
                sb.append("  sep = { bytes[pos] }\n");
                sb.append("  pos = pos + 1\n");
            } else if ("CRC16".equals(token) || "CRC8".equals(token)) {
                boolean modbus = "CRC16".equals(token);
                if (modbus) {
                    sb.append("  if pos + 1 > #bytes or bit.crc16(bytes, 1, pos - 1) ~= bit.uint16le(bytes, pos) then error('CRC16 校验失败') end\n");
                    sb.append("  pos = pos + 2\n");
                } else {
                    sb.append("  if pos > #bytes or bit.crc8(bytes, 1, pos - 1) ~= bytes[pos] then error('CRC8 校验失败') end\n");
                    sb.append("  pos = pos + 1\n");
                }
            } else if ("D?".equals(token) || "STR?".equals(token) || "GPS".equals(token)) {
                emitVariableTag(sb, index, token, next);
            } else {
                emitFixedTag(sb, index, token);
            }
        }

        sb.append("  if pos ~= #bytes + 1 then error('Unconsumed payload bytes') end\n");
        sb.append("  return fields\n");
        sb.append("end");
        return new CompiledCodec(sb.toString(), matchedTokens);
    }

    public static CompiledCodec compileJsonPath(String definition, String mappingJson) {
        String safeDef = definition == null ? "" : definition.trim();
        IotSandboxCodecRunner.boundedJson(safeDef);
        JSONObject mapping = parseMapping(mappingJson);
        if (mapping.isEmpty() && !safeDef.isEmpty()) {
            mapping = JSONUtil.parseObj(safeDef);
        }
        require(!mapping.isEmpty(), "JSONPATH mapping required");
        Map<String, String> paths = new LinkedHashMap<String, String>();
        for (String key : mapping.keySet()) {
            String path = mapping.getStr(key);
            if (path != null && path.startsWith("$.")) {
                path = path.substring(2);
            }
            require(path != null && JSON_PATH.matcher(path).matches(), "Invalid JSON path");
            paths.put(key, path);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("-- JSONPath 规则自动编译为 Lua 脚本\n");
        sb.append("function decode(hex, text, bytes)\n");
        sb.append("  local data = json.decode(text)\n");
        sb.append("  local fields = {}\n");
        for (Map.Entry<String, String> entry : paths.entrySet()) {
            sb.append("  fields[").append(luaString(entry.getKey())).append("] = json.getPath(data, ")
                    .append(luaString(entry.getValue())).append(")\n");
        }
        sb.append("  return fields\n");
        sb.append("end");
        return new CompiledCodec(sb.toString(), new ArrayList<String>(paths.keySet()));
    }

    private static void emitVariableTag(StringBuilder sb, int index, String token, String next) {
        if (next.startsWith("CRC")) {
            int tailLen = "CRC16".equals(next) ? 2 : 1;
            sb.append("  local stop_").append(index).append(" = #bytes - ").append(tailLen).append('\n');
        } else if (isLiteral(next)) {
            byte[] delimBytes = literalBytes(next);
            sb.append("  local stop_delim_").append(index).append(" = ").append(emitByteTable(delimBytes)).append('\n');
            sb.append("  local hit_").append(index).append(" = bit.findBytes(bytes, pos, stop_delim_").append(index).append(")\n");
            sb.append("  if hit_").append(index).append(" == nil then error(")
                    .append(luaString("Missing delimiter [" + next + "]")).append(") end\n");
            sb.append("  local stop_").append(index).append(" = hit_").append(index).append(" - 1\n");
        } else if ("S?".equals(next)) {
            sb.append("  local hit_").append(index).append(" = bit.findAutoSep(bytes, pos)\n");
            sb.append("  if hit_").append(index).append(" == nil then error('Missing delimiter [S?]') end\n");
            sb.append("  local stop_").append(index).append(" = hit_").append(index).append(" - 1\n");
        } else {
            require(next.isEmpty(), "Variable-width tag needs delimiter");
            sb.append("  local stop_").append(index).append(" = #bytes\n");
        }

        sb.append("  if stop_").append(index).append(" < pos - 1 then error('Truncated frame') end\n");
        if ("GPS".equals(token)) {
            sb.append("  putField(bit.parseGps(bit.sliceStr(bytes, pos, stop_").append(index).append(")))\n");
        } else {
            boolean allowRepeat = !next.startsWith("S");
            String convertExpr = "STR?".equals(token) ? "segStr" : "bit.parseNumber(segStr)";
            sb.append("  local segStart_").append(index).append(" = pos\n");
            sb.append("  local cur_").append(index).append(" = pos\n");
            sb.append("  while cur_").append(index).append(" <= stop_").append(index).append(" + 1 do\n");
            if (allowRepeat) {
                sb.append("    local isHit = sep ~= nil and cur_").append(index).append(" <= stop_").append(index)
                        .append(" and cur_").append(index).append(" + #sep - 1 <= stop_").append(index)
                        .append(" and bit.bytesMatch(bytes, cur_").append(index).append(", sep)\n");
            } else {
                sb.append("    local isHit = false\n");
            }
            sb.append("    if cur_").append(index).append(" == stop_").append(index).append(" + 1 or isHit then\n");
            sb.append("      local segStr = bit.sliceStr(bytes, segStart_").append(index).append(", cur_").append(index).append(" - 1)\n");
            sb.append("      putField(").append(convertExpr).append(")\n");
            sb.append("      if isHit then\n");
            sb.append("        cur_").append(index).append(" = cur_").append(index).append(" + #sep\n");
            sb.append("        segStart_").append(index).append(" = cur_").append(index).append('\n');
            sb.append("      else\n");
            sb.append("        cur_").append(index).append(" = cur_").append(index).append(" + 1\n");
            sb.append("      end\n");
            sb.append("    else\n");
            sb.append("      cur_").append(index).append(" = cur_").append(index).append(" + 1\n");
            sb.append("    end\n");
            sb.append("  end\n");
        }
        sb.append("  pos = stop_").append(index).append(" + 1\n");
    }

    private static void emitFixedTag(StringBuilder sb, int index, String token) {
        Matcher matcher = FIXED.matcher(token);
        require(matcher.matches(), "Unknown tag: " + token);
        String kind = matcher.group(1);
        int width = Integer.parseInt(matcher.group(2));
        String order = matcher.group(3);
        require(width > 0, "Truncated tag: " + token);

        sb.append("  if pos + ").append(width - 1).append(" > #bytes then error(")
                .append(luaString("Truncated tag: " + token)).append(") end\n");
        if ("SN".equals(kind)) {
            sb.append("  pos = pos + ").append(width).append('\n');
            return;
        }
        require(width <= 8, "Integer width must be 1..8");
        if (order != null) {
            validateByteOrder(width, order);
        }
        if ("DSF".equals(kind)) {
            require(width == 4, "DSF requires four bytes");
            String fn = "float32be";
            if ("DCBA".equals(order)) fn = "float32le";
            else if ("BADC".equals(order)) fn = "float32badc";
            else if ("CDAB".equals(order)) fn = "float32cdab";
            sb.append("  putField(bit.").append(fn).append("(bytes, pos))\n");
        } else {
            boolean signed = "D".equals(kind);
            sb.append("  putField(bit.readInt(bytes, pos, ").append(width).append(", ")
                    .append(luaString(order == null ? "" : order)).append(", ")
                    .append(signed ? "true" : "false").append("))\n");
        }
        sb.append("  pos = pos + ").append(width).append('\n');
    }

    private static void validateByteOrder(int width, String order) {
        String forward = "ABCDEFGH".substring(0, width);
        String reverse = new StringBuilder(forward).reverse().toString();
        if (order.equals(forward) || order.equals(reverse)) return;
        if (width == 4 && ("BADC".equals(order) || "CDAB".equals(order))) return;
        throw new IllegalArgumentException("Invalid byte order: " + order);
    }

    private static JSONObject parseMapping(String mappingJson) {
        if (mappingJson == null || mappingJson.trim().isEmpty()) {
            return new JSONObject();
        }
        IotSandboxCodecRunner.boundedJson(mappingJson);
        return JSONUtil.parseObj(mappingJson);
    }

    private static String emitLuaMappingTable(JSONObject mapping) {
        if (mapping == null || mapping.isEmpty()) return "{}";
        StringBuilder sb = new StringBuilder("{ ");
        int count = 0;
        for (String key : mapping.keySet()) {
            if (count++ > 0) sb.append(", ");
            sb.append('[').append(luaString(key)).append("] = ");
            Object alias = mapping.get(key);
            if (alias instanceof JSONObject) {
                JSONObject spec = (JSONObject) alias;
                sb.append("{ ");
                int sc = 0;
                if (spec.containsKey("identifier")) {
                    sb.append("identifier = ").append(luaString(spec.getStr("identifier")));
                    sc++;
                }
                if (spec.containsKey("scale")) {
                    if (sc > 0) sb.append(", ");
                    sb.append("scale = ").append(luaString(String.valueOf(spec.get("scale"))));
                }
                sb.append(" }");
            } else {
                sb.append(luaString(String.valueOf(alias)));
            }
        }
        sb.append(" }");
        return sb.toString();
    }

    private static boolean isLiteral(String token) {
        return token.matches("(?s)(?:H|HE|S|SE|T|TE):.*");
    }

    private static byte[] literalBytes(String token) {
        int colon = token.indexOf(':');
        byte[] value = token.substring(0, colon).endsWith("E")
                ? IotSandboxCodecRunner.unhex(token.substring(colon + 1))
                : token.substring(colon + 1).getBytes(StandardCharsets.US_ASCII);
        require(value.length > 0, "Empty literal tag");
        return value;
    }

    private static String emitByteTable(byte[] data) {
        StringBuilder sb = new StringBuilder("{ ");
        for (int i = 0; i < data.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(data[i] & 0xFF);
        }
        sb.append(" }");
        return sb.toString();
    }

    private static String luaString(String raw) {
        String s = raw == null ? "" : raw;
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'").replace("\r", "\\r").replace("\n", "\\n") + "'";
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
