package com.ruoyi.vlstream.pro.iot.codec;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure JDK 8 bounded sandboxed Lua interpreter for IoT payload codecs (decode & encode).
 * Zero reflection, zero OS/IO/network access, deterministic step limit against infinite loops.
 */
public final class IotLuaSandboxEngine {

    public static final int MAX_SOURCE = 16384;
    public static final int MAX_TOKENS = 4096;
    public static final int MAX_STEPS = 20000;
    public static final int MAX_DEPTH = 64;
    public static final int MAX_TABLE_ENTRIES = 1024;
    public static final int MAX_STRING_LEN = 16384;

    private static final Pattern SAFE_FMT = Pattern.compile("%(0?\\d*(?:\\.\\d+)?)([dxXfs%])");
    private static final char[] HEX_CHARS = "0123456789ABCDEF".toCharArray();

    private IotLuaSandboxEngine() {
    }

    public static final class EncodeResult {
        private final String encodedHex;
        private final String encodedText;
        private final int byteLength;

        public EncodeResult(String encodedHex, String encodedText, int byteLength) {
            this.encodedHex = encodedHex;
            this.encodedText = encodedText;
            this.byteLength = byteLength;
        }

        public String getEncodedHex() {
            return encodedHex;
        }

        public String getEncodedText() {
            return encodedText;
        }

        public int getByteLength() {
            return byteLength;
        }
    }

    public static void validateSyntax(String source) {
        if (source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("Lua 脚本不能为空");
        }
        parseSource(source);
    }

    public static Map<String, Object> decode(String source, String hex, String text, byte[] bytes) {
        List<Stmt> chunk = parseSource(source);
        Env globals = createGlobals();
        String safeHex = hex == null ? "" : hex;
        String safeText = text == null ? "" : text;
        byte[] safeBytes = bytes == null ? new byte[0] : bytes;
        LuaTable bytesTable = byteArrayToLuaTable(safeBytes);
        globals.define("hex", safeHex);
        globals.define("text", safeText);
        globals.define("bytes", bytesTable);

        Evaluator eval = new Evaluator(globals);
        Object returned = eval.execChunk(chunk);
        if (returned == null) {
            Object fn = globals.get("decode");
            if (fn instanceof LuaFunc) {
                returned = eval.callFunc((LuaFunc) fn, Arrays.<Object>asList(safeHex, safeText, bytesTable));
            }
        }
        if (!(returned instanceof LuaTable)) {
            throw new IllegalArgumentException("Lua decode 必须返回键值表（table），例如 return { temperature = 26.5 }");
        }
        Object javaObj = toJavaValue(returned, 0);
        if (!(javaObj instanceof Map)) {
            throw new IllegalArgumentException("Lua decode 必须返回带属性名的键值表（table）");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) javaObj;
        return map;
    }

    public static EncodeResult encode(String source, Map<String, Object> command) {
        List<Stmt> chunk = parseSource(source);
        Env globals = createGlobals();
        Map<String, Object> safeCmd = command == null ? Collections.<String, Object>emptyMap() : command;
        LuaTable cmdTable = (LuaTable) fromJavaValue(safeCmd, 0);
        Object paramsRaw = safeCmd.get("params");
        LuaTable paramsTable = paramsRaw instanceof Map
                ? (LuaTable) fromJavaValue(paramsRaw, 0)
                : cmdTable;
        globals.define("command", cmdTable);
        globals.define("params", paramsTable);

        Evaluator eval = new Evaluator(globals);
        Object returned = eval.execChunk(chunk);
        if (returned == null) {
            Object fn = globals.get("encode");
            if (fn instanceof LuaFunc) {
                returned = eval.callFunc((LuaFunc) fn, Arrays.<Object>asList(cmdTable, paramsTable));
            }
        }
        return normalizeEncodeResult(returned);
    }

    private static EncodeResult normalizeEncodeResult(Object value) {
        if (value == null) {
            throw new IllegalArgumentException("Lua encode 未返回编码结果（请返回 { hex = ... }、{ text = ... } 或字节数组）");
        }
        if (value instanceof String) {
            String str = (String) value;
            byte[] raw = str.getBytes(StandardCharsets.UTF_8);
            return new EncodeResult(bytesToHex(raw), str, raw.length);
        }
        if (value instanceof LuaTable) {
            LuaTable table = (LuaTable) value;
            Object hexVal = table.get("hex");
            Object textVal = table.get("text");
            Object bytesVal = table.get("bytes");
            if (hexVal instanceof String) {
                byte[] parsed = IotSandboxCodecRunner.unhex((String) hexVal);
                String textOut = textVal == null ? null : toLuaString(textVal);
                return new EncodeResult(bytesToHex(parsed), textOut, parsed.length);
            }
            if (bytesVal instanceof LuaTable) {
                byte[] raw = luaTableToByteArray((LuaTable) bytesVal);
                String textOut = textVal == null ? null : toLuaString(textVal);
                return new EncodeResult(bytesToHex(raw), textOut, raw.length);
            }
            if (textVal != null) {
                String str = toLuaString(textVal);
                byte[] raw = str.getBytes(StandardCharsets.UTF_8);
                return new EncodeResult(bytesToHex(raw), str, raw.length);
            }
            if (table.isPureArray() && table.size() > 0 && allNumbers(table)) {
                byte[] raw = luaTableToByteArray(table);
                return new EncodeResult(bytesToHex(raw), null, raw.length);
            }
            String json = JSONUtil.toJsonStr(toJavaValue(table, 0));
            byte[] raw = json.getBytes(StandardCharsets.UTF_8);
            return new EncodeResult(bytesToHex(raw), json, raw.length);
        }
        throw new IllegalArgumentException("Lua encode 返回值类型不支持，请返回表或字符串");
    }

    private static boolean allNumbers(LuaTable table) {
        int len = table.arrayLength();
        for (int i = 1; i <= len; i++) {
            if (!(table.get(i) instanceof Number)) {
                return false;
            }
        }
        return len > 0;
    }

    private static List<Stmt> parseSource(String source) {
        require(source != null && source.length() <= MAX_SOURCE, "Lua script too large");
        List<Token> tokens = tokenize(source);
        Parser parser = new Parser(tokens);
        return parser.parseChunk();
    }

    // ==================== Lexer ====================

    private enum TokType {
        IDENT, NUMBER, STRING, KEYWORD, OP, EOF
    }

    private static final class Token {
        final TokType type;
        final String text;
        final int line;

        Token(TokType type, String text, int line) {
            this.type = type;
            this.text = text;
            this.line = line;
        }
    }

    private static final Map<String, Boolean> KEYWORDS = new HashMap<String, Boolean>();
    static {
        for (String kw : Arrays.asList(
                "local", "function", "return", "if", "then", "elseif", "else", "end",
                "for", "in", "while", "do", "break", "and", "or", "not", "true", "false", "nil")) {
            KEYWORDS.put(kw, Boolean.TRUE);
        }
    }

    private static List<Token> tokenize(String src) {
        List<Token> out = new ArrayList<Token>();
        int n = src.length();
        int i = 0;
        int line = 1;
        while (i < n) {
            char c = src.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\f') {
                i++;
                continue;
            }
            if (c == '\n') {
                line++;
                i++;
                continue;
            }
            // Comments
            if (c == '-' && i + 1 < n && src.charAt(i + 1) == '-') {
                i += 2;
                if (i + 1 < n && src.charAt(i) == '[' && src.charAt(i + 1) == '[') {
                    i += 2;
                    int close = src.indexOf("]]", i);
                    require(close >= 0, "Lua: 未闭合的块注释 --[[ ... ]] (第 " + line + " 行)");
                    for (int k = i; k < close; k++) {
                        if (src.charAt(k) == '\n') line++;
                    }
                    i = close + 2;
                } else {
                    while (i < n && src.charAt(i) != '\n') i++;
                }
                continue;
            }
            require(out.size() < MAX_TOKENS, "Lua: 脚本 Token 数量超过上限 (" + MAX_TOKENS + ")");
            // Strings
            if (c == '"' || c == '\'') {
                char quote = c;
                i++;
                StringBuilder sb = new StringBuilder();
                boolean closed = false;
                while (i < n) {
                    char ch = src.charAt(i++);
                    if (ch == quote) {
                        closed = true;
                        break;
                    }
                    if (ch == '\n') {
                        throw new IllegalArgumentException("Lua: 字符串未闭合 (第 " + line + " 行)");
                    }
                    if (ch == '\\') {
                        require(i < n, "Lua: 字符串转义不完整 (第 " + line + " 行)");
                        char esc = src.charAt(i++);
                        switch (esc) {
                            case 'n': sb.append('\n'); break;
                            case 'r': sb.append('\r'); break;
                            case 't': sb.append('\t'); break;
                            case '\\': sb.append('\\'); break;
                            case '"': sb.append('"'); break;
                            case '\'': sb.append('\''); break;
                            case '0': sb.append('\0'); break;
                            case 'x':
                                require(i + 2 <= n, "Lua: 无效的 \\x 转义 (第 " + line + " 行)");
                                int code = Integer.parseInt(src.substring(i, i + 2), 16);
                                sb.append((char) code);
                                i += 2;
                                break;
                            default:
                                sb.append(esc);
                        }
                    } else {
                        sb.append(ch);
                    }
                    require(sb.length() <= MAX_STRING_LEN, "Lua: 字符串长度超过上限");
                }
                require(closed, "Lua: 字符串未闭合 (第 " + line + " 行)");
                out.add(new Token(TokType.STRING, sb.toString(), line));
                continue;
            }
            // Numbers (hex or decimal)
            if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(src.charAt(i + 1)))) {
                int start = i;
                if (c == '0' && i + 1 < n && (src.charAt(i + 1) == 'x' || src.charAt(i + 1) == 'X')) {
                    i += 2;
                    while (i < n && isHexDigit(src.charAt(i))) i++;
                } else {
                    while (i < n && Character.isDigit(src.charAt(i))) i++;
                    if (i < n && src.charAt(i) == '.' && (i + 1 >= n || src.charAt(i + 1) != '.')) {
                        i++;
                        while (i < n && Character.isDigit(src.charAt(i))) i++;
                    }
                }
                out.add(new Token(TokType.NUMBER, src.substring(start, i), line));
                continue;
            }
            // Identifiers / Keywords
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n && (Character.isLetterOrDigit(src.charAt(i)) || src.charAt(i) == '_')) i++;
                String word = src.substring(start, i);
                TokType type = KEYWORDS.containsKey(word) ? TokType.KEYWORD : TokType.IDENT;
                out.add(new Token(type, word, line));
                continue;
            }
            // Multi-char operators
            if (i + 1 < n) {
                String two = src.substring(i, i + 2);
                if ("!=".equals(two)) {
                    throw new IllegalArgumentException("Lua 请使用 ~= 代替 != (第 " + line + " 行)");
                }
                if ("==".equals(two) || "~=".equals(two) || "<=".equals(two) || ">=".equals(two)
                        || "<<".equals(two) || ">>".equals(two) || "//".equals(two) || "..".equals(two)) {
                    out.add(new Token(TokType.OP, two, line));
                    i += 2;
                    continue;
                }
            }
            // Single-char operators / punctuation
            if ("+-*/%=<>(){}[],;:.#&|~".indexOf(c) >= 0) {
                out.add(new Token(TokType.OP, String.valueOf(c), line));
                i++;
                continue;
            }
            throw new IllegalArgumentException("Lua: 非法字符 '" + c + "' (第 " + line + " 行)");
        }
        out.add(new Token(TokType.EOF, "", line));
        return out;
    }

    private static boolean isHexDigit(char ch) {
        return (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
    }

    // ==================== AST ====================

    private interface Stmt {
    }

    private interface Expr {
    }

    private static final class LocalStmt implements Stmt {
        final String name;
        final Expr init;

        LocalStmt(String name, Expr init) {
            this.name = name;
            this.init = init;
        }
    }

    private static final class AssignStmt implements Stmt {
        final Expr target;
        final Expr value;

        AssignStmt(Expr target, Expr value) {
            this.target = target;
            this.value = value;
        }
    }

    private static final class ExprStmt implements Stmt {
        final Expr expr;

        ExprStmt(Expr expr) {
            this.expr = expr;
        }
    }

    private static final class ReturnStmt implements Stmt {
        final Expr value;

        ReturnStmt(Expr value) {
            this.value = value;
        }
    }

    private static final class BreakStmt implements Stmt {
    }

    private static final class IfBranch {
        final Expr cond;
        final List<Stmt> body;

        IfBranch(Expr cond, List<Stmt> body) {
            this.cond = cond;
            this.body = body;
        }
    }

    private static final class IfStmt implements Stmt {
        final List<IfBranch> branches;
        final List<Stmt> elseBody;

        IfStmt(List<IfBranch> branches, List<Stmt> elseBody) {
            this.branches = branches;
            this.elseBody = elseBody;
        }
    }

    private static final class WhileStmt implements Stmt {
        final Expr cond;
        final List<Stmt> body;

        WhileStmt(Expr cond, List<Stmt> body) {
            this.cond = cond;
            this.body = body;
        }
    }

    private static final class ForRangeStmt implements Stmt {
        final String var;
        final Expr start;
        final Expr end;
        final Expr step;
        final List<Stmt> body;

        ForRangeStmt(String var, Expr start, Expr end, Expr step, List<Stmt> body) {
            this.var = var;
            this.start = start;
            this.end = end;
            this.step = step;
            this.body = body;
        }
    }

    private static final class ForInStmt implements Stmt {
        final String keyVar;
        final String valVar;
        final Expr iterExpr;
        final List<Stmt> body;

        ForInStmt(String keyVar, String valVar, Expr iterExpr, List<Stmt> body) {
            this.keyVar = keyVar;
            this.valVar = valVar;
            this.iterExpr = iterExpr;
            this.body = body;
        }
    }

    private static final class FuncDeclStmt implements Stmt {
        final boolean isLocal;
        final String name;
        final List<String> params;
        final List<Stmt> body;

        FuncDeclStmt(boolean isLocal, String name, List<String> params, List<Stmt> body) {
            this.isLocal = isLocal;
            this.name = name;
            this.params = params;
            this.body = body;
        }
    }

    private static final class LiteralExpr implements Expr {
        final Object value;

        LiteralExpr(Object value) {
            this.value = value;
        }
    }

    private static final class VarExpr implements Expr {
        final String name;

        VarExpr(String name) {
            this.name = name;
        }
    }

    private static final class IndexExpr implements Expr {
        final Expr target;
        final Expr key;

        IndexExpr(Expr target, Expr key) {
            this.target = target;
            this.key = key;
        }
    }

    private static final class CallExpr implements Expr {
        final Expr callee;
        final Expr selfReceiver;
        final List<Expr> args;

        CallExpr(Expr callee, Expr selfReceiver, List<Expr> args) {
            this.callee = callee;
            this.selfReceiver = selfReceiver;
            this.args = args;
        }
    }

    private static final class UnaryExpr implements Expr {
        final String op;
        final Expr right;

        UnaryExpr(String op, Expr right) {
            this.op = op;
            this.right = right;
        }
    }

    private static final class BinaryExpr implements Expr {
        final String op;
        final Expr left;
        final Expr right;

        BinaryExpr(String op, Expr left, Expr right) {
            this.op = op;
            this.left = left;
            this.right = right;
        }
    }

    private static final class TableEntry {
        final Expr key; // null for positional element
        final Expr value;

        TableEntry(Expr key, Expr value) {
            this.key = key;
            this.value = value;
        }
    }

    private static final class TableExpr implements Expr {
        final List<TableEntry> entries;

        TableExpr(List<TableEntry> entries) {
            this.entries = entries;
        }
    }

    private static final class FuncExpr implements Expr {
        final List<String> params;
        final List<Stmt> body;

        FuncExpr(List<String> params, List<Stmt> body) {
            this.params = params;
            this.body = body;
        }
    }

    // ==================== Parser ====================

    private static final class Parser {
        private final List<Token> tokens;
        private int pos;
        private int depth;

        Parser(List<Token> tokens) {
            this.tokens = tokens;
        }

        Token peek() {
            return tokens.get(Math.min(pos, tokens.size() - 1));
        }

        Token peek(int offset) {
            return tokens.get(Math.min(pos + offset, tokens.size() - 1));
        }

        boolean is(String text) {
            Token t = peek();
            return t.type != TokType.EOF && t.text.equals(text);
        }

        boolean take(String text) {
            if (is(text)) {
                pos++;
                return true;
            }
            return false;
        }

        void expect(String text) {
            Token t = peek();
            require(take(text), "Lua: 期望 '" + text + "'，实际为 '" + (t.type == TokType.EOF ? "EOF" : t.text) + "' (第 " + t.line + " 行)");
        }

        String expectIdent() {
            Token t = peek();
            require(t.type == TokType.IDENT, "Lua: 期望标识符，实际为 '" + (t.type == TokType.EOF ? "EOF" : t.text) + "' (第 " + t.line + " 行)");
            pos++;
            return t.text;
        }

        void enterDepth() {
            require(++depth <= MAX_DEPTH, "Lua: 语法嵌套过深");
        }

        void leaveDepth() {
            depth--;
        }

        List<Stmt> parseChunk() {
            List<Stmt> stmts = parseBlock();
            require(peek().type == TokType.EOF, "Lua: 意外的结尾语法 '" + peek().text + "' (第 " + peek().line + " 行)");
            return stmts;
        }

        List<Stmt> parseBlock() {
            enterDepth();
            try {
                List<Stmt> list = new ArrayList<Stmt>();
                while (peek().type != TokType.EOF
                        && !is("end") && !is("else") && !is("elseif")) {
                    if (take(";")) {
                        continue;
                    }
                    list.add(parseStmt());
                    take(";");
                }
                return list;
            } finally {
                leaveDepth();
            }
        }

        Stmt parseStmt() {
            if (take("local")) {
                if (take("function")) {
                    String name = expectIdent();
                    List<String> params = parseParamList();
                    List<Stmt> body = parseBlock();
                    expect("end");
                    return new FuncDeclStmt(true, name, params, body);
                }
                String name = expectIdent();
                Expr init = take("=") ? parseExpr() : null;
                return new LocalStmt(name, init);
            }
            if (take("function")) {
                String name = expectIdent();
                if (take(".")) {
                    name = name + "." + expectIdent();
                }
                List<String> params = parseParamList();
                List<Stmt> body = parseBlock();
                expect("end");
                return new FuncDeclStmt(false, name, params, body);
            }
            if (take("if")) {
                List<IfBranch> branches = new ArrayList<IfBranch>();
                Expr cond = parseExpr();
                expect("then");
                branches.add(new IfBranch(cond, parseBlock()));
                while (take("elseif")) {
                    Expr ec = parseExpr();
                    expect("then");
                    branches.add(new IfBranch(ec, parseBlock()));
                }
                List<Stmt> elseBody = take("else") ? parseBlock() : null;
                expect("end");
                return new IfStmt(branches, elseBody);
            }
            if (take("while")) {
                Expr cond = parseExpr();
                expect("do");
                List<Stmt> body = parseBlock();
                expect("end");
                return new WhileStmt(cond, body);
            }
            if (take("for")) {
                String first = expectIdent();
                if (take("=")) {
                    Expr start = parseExpr();
                    expect(",");
                    Expr end = parseExpr();
                    Expr step = take(",") ? parseExpr() : null;
                    expect("do");
                    List<Stmt> body = parseBlock();
                    expect("end");
                    return new ForRangeStmt(first, start, end, step, body);
                }
                String second = take(",") ? expectIdent() : null;
                expect("in");
                Expr iter = parseExpr();
                expect("do");
                List<Stmt> body = parseBlock();
                expect("end");
                return new ForInStmt(first, second, iter, body);
            }
            if (take("break")) {
                return new BreakStmt();
            }
            if (take("return")) {
                Expr val = null;
                if (peek().type != TokType.EOF && !is("end") && !is("else") && !is("elseif") && !is(";")) {
                    val = parseExpr();
                }
                return new ReturnStmt(val);
            }
            Expr expr = parsePostfix();
            if (take("=")) {
                require(expr instanceof VarExpr || expr instanceof IndexExpr,
                        "Lua: 赋值左侧必须是变量或表字段 (第 " + peek().line + " 行)");
                return new AssignStmt(expr, parseExpr());
            }
            return new ExprStmt(expr);
        }

        List<String> parseParamList() {
            expect("(");
            List<String> params = new ArrayList<String>();
            if (!is(")")) {
                params.add(expectIdent());
                while (take(",")) {
                    params.add(expectIdent());
                }
            }
            expect(")");
            return params;
        }

        Expr parseExpr() {
            return parseOr();
        }

        Expr parseOr() {
            Expr left = parseAnd();
            while (take("or")) {
                left = new BinaryExpr("or", left, parseAnd());
            }
            return left;
        }

        Expr parseAnd() {
            Expr left = parseCompare();
            while (take("and")) {
                left = new BinaryExpr("and", left, parseCompare());
            }
            return left;
        }

        Expr parseCompare() {
            Expr left = parseConcat();
            while (is("==") || is("~=") || is("<") || is("<=") || is(">") || is(">=")) {
                String op = tokens.get(pos++).text;
                left = new BinaryExpr(op, left, parseConcat());
            }
            return left;
        }

        Expr parseConcat() {
            Expr left = parseBitOr();
            if (take("..")) {
                return new BinaryExpr("..", left, parseConcat());
            }
            return left;
        }

        Expr parseBitOr() {
            Expr left = parseBitXor();
            while (take("|")) {
                left = new BinaryExpr("|", left, parseBitXor());
            }
            return left;
        }

        Expr parseBitXor() {
            Expr left = parseBitAnd();
            while (take("~")) {
                left = new BinaryExpr("~", left, parseBitAnd());
            }
            return left;
        }

        Expr parseBitAnd() {
            Expr left = parseShift();
            while (take("&")) {
                left = new BinaryExpr("&", left, parseShift());
            }
            return left;
        }

        Expr parseShift() {
            Expr left = parseAdd();
            while (is("<<") || is(">>")) {
                String op = tokens.get(pos++).text;
                left = new BinaryExpr(op, left, parseAdd());
            }
            return left;
        }

        Expr parseAdd() {
            Expr left = parseMul();
            while (is("+") || is("-")) {
                String op = tokens.get(pos++).text;
                left = new BinaryExpr(op, left, parseMul());
            }
            return left;
        }

        Expr parseMul() {
            Expr left = parseUnary();
            while (is("*") || is("/") || is("//") || is("%")) {
                String op = tokens.get(pos++).text;
                left = new BinaryExpr(op, left, parseUnary());
            }
            return left;
        }

        Expr parseUnary() {
            enterDepth();
            try {
                if (take("not")) return new UnaryExpr("not", parseUnary());
                if (take("-")) return new UnaryExpr("-", parseUnary());
                if (take("#")) return new UnaryExpr("#", parseUnary());
                if (take("~")) return new UnaryExpr("~", parseUnary());
                return parsePostfix();
            } finally {
                leaveDepth();
            }
        }

        Expr parsePostfix() {
            Expr expr = parsePrimary();
            while (true) {
                if (take(".")) {
                    String field = expectIdent();
                    expr = new IndexExpr(expr, new LiteralExpr(field));
                } else if (take("[")) {
                    Expr key = parseExpr();
                    expect("]");
                    expr = new IndexExpr(expr, key);
                } else if (take(":")) {
                    String method = expectIdent();
                    List<Expr> args = parseArgs();
                    expr = new CallExpr(new IndexExpr(expr, new LiteralExpr(method)), expr, args);
                } else if (is("(")) {
                    expr = new CallExpr(expr, null, parseArgs());
                } else {
                    break;
                }
            }
            return expr;
        }

        List<Expr> parseArgs() {
            expect("(");
            List<Expr> args = new ArrayList<Expr>();
            if (!is(")")) {
                args.add(parseExpr());
                while (take(",")) {
                    args.add(parseExpr());
                }
            }
            expect(")");
            return args;
        }

        Expr parsePrimary() {
            Token t = peek();
            if (t.type == TokType.NUMBER) {
                pos++;
                if (t.text.startsWith("0x") || t.text.startsWith("0X")) {
                    return new LiteralExpr((double) Long.parseLong(t.text.substring(2), 16));
                }
                return new LiteralExpr(Double.parseDouble(t.text));
            }
            if (t.type == TokType.STRING) {
                pos++;
                return new LiteralExpr(t.text);
            }
            if (take("true")) return new LiteralExpr(Boolean.TRUE);
            if (take("false")) return new LiteralExpr(Boolean.FALSE);
            if (take("nil")) return new LiteralExpr(null);
            if (take("(")) {
                Expr inner = parseExpr();
                expect(")");
                return inner;
            }
            if (take("{")) {
                return parseTable();
            }
            if (take("function")) {
                List<String> params = parseParamList();
                List<Stmt> body = parseBlock();
                expect("end");
                return new FuncExpr(params, body);
            }
            if (t.type == TokType.IDENT) {
                pos++;
                return new VarExpr(t.text);
            }
            throw new IllegalArgumentException("Lua: 意外的表达式 '" + (t.type == TokType.EOF ? "EOF" : t.text) + "' (第 " + t.line + " 行)");
        }

        Expr parseTable() {
            enterDepth();
            try {
                List<TableEntry> entries = new ArrayList<TableEntry>();
                while (!take("}")) {
                    if (is("[")) {
                        take("[");
                        Expr key = parseExpr();
                        expect("]");
                        expect("=");
                        Expr val = parseExpr();
                        entries.add(new TableEntry(key, val));
                    } else if (peek().type == TokType.IDENT && peek(1).type == TokType.OP && "=".equals(peek(1).text)) {
                        String keyName = expectIdent();
                        expect("=");
                        Expr val = parseExpr();
                        entries.add(new TableEntry(new LiteralExpr(keyName), val));
                    } else {
                        entries.add(new TableEntry(null, parseExpr()));
                    }
                    if (!take(",") && !take(";")) {
                        expect("}");
                        break;
                    }
                }
                return new TableExpr(entries);
            } finally {
                leaveDepth();
            }
        }
    }

    // ==================== Runtime Types ====================

    private static final class LuaTable {
        final LinkedHashMap<Object, Object> entries = new LinkedHashMap<Object, Object>();

        static Object normalizeKey(Object key) {
            if (key instanceof Number) {
                double d = ((Number) key).doubleValue();
                if (Double.isFinite(d) && d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                    return Integer.valueOf((int) d);
                }
                return Double.valueOf(d);
            }
            return key;
        }

        Object get(Object key) {
            return key == null ? null : entries.get(normalizeKey(key));
        }

        void set(Object key, Object value) {
            require(key != null, "Lua: table key 不能为 nil");
            Object nk = normalizeKey(key);
            if (value == null) {
                entries.remove(nk);
            } else {
                if (!entries.containsKey(nk)) {
                    require(entries.size() < MAX_TABLE_ENTRIES, "Lua: table 元素数量超过上限 (" + MAX_TABLE_ENTRIES + ")");
                }
                entries.put(nk, value);
            }
        }

        int arrayLength() {
            int i = 1;
            while (entries.containsKey(Integer.valueOf(i))) {
                i++;
            }
            return i - 1;
        }

        int size() {
            return entries.size();
        }

        boolean isPureArray() {
            int len = arrayLength();
            return len == entries.size();
        }
    }

    private static final class Env {
        final Env parent;
        final Map<String, Object> vars = new HashMap<String, Object>();

        Env(Env parent) {
            this.parent = parent;
        }

        void define(String name, Object value) {
            vars.put(name, value);
        }

        Object get(String name) {
            if (vars.containsKey(name)) return vars.get(name);
            return parent != null ? parent.get(name) : null;
        }

        void assign(String name, Object value) {
            Env cur = this;
            while (cur != null) {
                if (cur.vars.containsKey(name)) {
                    cur.vars.put(name, value);
                    return;
                }
                cur = cur.parent;
            }
            // Assign to root/global scope if not yet declared local
            Env root = this;
            while (root.parent != null) root = root.parent;
            root.vars.put(name, value);
        }
    }

    private interface LuaFunc {
        Object invoke(Evaluator eval, List<Object> args);
    }

    private static final class UserFunc implements LuaFunc {
        final Env closure;
        final List<String> params;
        final List<Stmt> body;

        UserFunc(Env closure, List<String> params, List<Stmt> body) {
            this.closure = closure;
            this.params = params;
            this.body = body;
        }

        @Override
        public Object invoke(Evaluator eval, List<Object> args) {
            Env fnEnv = new Env(closure);
            for (int i = 0; i < params.size(); i++) {
                fnEnv.define(params.get(i), i < args.size() ? args.get(i) : null);
            }
            try {
                eval.execBlock(body, fnEnv);
                return null;
            } catch (ReturnSignal ret) {
                return ret.value;
            }
        }
    }

    private static final class IterDescriptor {
        final List<Object[]> items;

        IterDescriptor(List<Object[]> items) {
            this.items = items;
        }
    }

    private static final class ReturnSignal extends RuntimeException {
        final Object value;

        ReturnSignal(Object value) {
            super(null, null, false, false);
            this.value = value;
        }
    }

    private static final class BreakSignal extends RuntimeException {
        BreakSignal() {
            super(null, null, false, false);
        }
    }

    // ==================== Evaluator ====================

    private static final class Evaluator {
        final Env globals;
        int steps;
        int callDepth;

        Evaluator(Env globals) {
            this.globals = globals;
        }

        void step() {
            if (++steps > MAX_STEPS) {
                throw new IllegalArgumentException("Lua 脚本执行步数超过上限（可能存在死循环，已中止）");
            }
        }

        Object execChunk(List<Stmt> stmts) {
            try {
                execBlock(stmts, globals);
                return null;
            } catch (ReturnSignal ret) {
                return ret.value;
            }
        }

        void execBlock(List<Stmt> stmts, Env env) {
            for (Stmt stmt : stmts) {
                execStmt(stmt, env);
            }
        }

        void execStmt(Stmt stmt, Env env) {
            step();
            if (stmt instanceof LocalStmt) {
                LocalStmt ls = (LocalStmt) stmt;
                env.define(ls.name, ls.init == null ? null : evalExpr(ls.init, env));
                return;
            }
            if (stmt instanceof FuncDeclStmt) {
                FuncDeclStmt fd = (FuncDeclStmt) stmt;
                UserFunc fn = new UserFunc(env, fd.params, fd.body);
                if (fd.isLocal) {
                    env.define(fd.name, fn);
                } else if (fd.name.contains(".")) {
                    String[] parts = fd.name.split("\\.", 2);
                    Object obj = env.get(parts[0]);
                    require(obj instanceof LuaTable, "Lua: 目标表不存在: " + parts[0]);
                    ((LuaTable) obj).set(parts[1], fn);
                } else {
                    env.assign(fd.name, fn);
                }
                return;
            }
            if (stmt instanceof AssignStmt) {
                AssignStmt as = (AssignStmt) stmt;
                Object val = evalExpr(as.value, env);
                if (as.target instanceof VarExpr) {
                    env.assign(((VarExpr) as.target).name, val);
                } else {
                    IndexExpr idx = (IndexExpr) as.target;
                    Object target = evalExpr(idx.target, env);
                    require(target instanceof LuaTable, "Lua: 仅允许对表进行下标/字段赋值");
                    Object key = evalExpr(idx.key, env);
                    ((LuaTable) target).set(key, val);
                }
                return;
            }
            if (stmt instanceof ExprStmt) {
                evalExpr(((ExprStmt) stmt).expr, env);
                return;
            }
            if (stmt instanceof ReturnStmt) {
                ReturnStmt rs = (ReturnStmt) stmt;
                throw new ReturnSignal(rs.value == null ? null : evalExpr(rs.value, env));
            }
            if (stmt instanceof BreakStmt) {
                throw new BreakSignal();
            }
            if (stmt instanceof IfStmt) {
                IfStmt is = (IfStmt) stmt;
                for (IfBranch br : is.branches) {
                    if (isTruthy(evalExpr(br.cond, env))) {
                        execBlock(br.body, new Env(env));
                        return;
                    }
                }
                if (is.elseBody != null) {
                    execBlock(is.elseBody, new Env(env));
                }
                return;
            }
            if (stmt instanceof WhileStmt) {
                WhileStmt ws = (WhileStmt) stmt;
                while (isTruthy(evalExpr(ws.cond, env))) {
                    step();
                    try {
                        execBlock(ws.body, new Env(env));
                    } catch (BreakSignal ignored) {
                        break;
                    }
                }
                return;
            }
            if (stmt instanceof ForRangeStmt) {
                ForRangeStmt fr = (ForRangeStmt) stmt;
                double start = asNumber(evalExpr(fr.start, env));
                double end = asNumber(evalExpr(fr.end, env));
                double stepVal = fr.step == null ? 1d : asNumber(evalExpr(fr.step, env));
                require(stepVal != 0d, "Lua: for 循环步长不能为 0");
                for (double cur = start; stepVal > 0 ? cur <= end : cur >= end; cur += stepVal) {
                    step();
                    Env loopEnv = new Env(env);
                    loopEnv.define(fr.var, Double.valueOf(cur));
                    try {
                        execBlock(fr.body, loopEnv);
                    } catch (BreakSignal ignored) {
                        break;
                    }
                }
                return;
            }
            if (stmt instanceof ForInStmt) {
                ForInStmt fi = (ForInStmt) stmt;
                Object iter = evalExpr(fi.iterExpr, env);
                require(iter instanceof IterDescriptor, "Lua: for-in 仅支持 pairs(t) 或 ipairs(t)");
                for (Object[] pair : ((IterDescriptor) iter).items) {
                    step();
                    Env loopEnv = new Env(env);
                    loopEnv.define(fi.keyVar, pair[0]);
                    if (fi.valVar != null) {
                        loopEnv.define(fi.valVar, pair[1]);
                    }
                    try {
                        execBlock(fi.body, loopEnv);
                    } catch (BreakSignal ignored) {
                        break;
                    }
                }
            }
        }

        Object callFunc(LuaFunc fn, List<Object> args) {
            require(++callDepth <= MAX_DEPTH, "Lua: 函数调用栈溢出");
            try {
                step();
                return fn.invoke(this, args);
            } finally {
                callDepth--;
            }
        }

        Object evalExpr(Expr expr, Env env) {
            step();
            if (expr instanceof LiteralExpr) {
                return ((LiteralExpr) expr).value;
            }
            if (expr instanceof VarExpr) {
                return env.get(((VarExpr) expr).name);
            }
            if (expr instanceof FuncExpr) {
                FuncExpr fe = (FuncExpr) expr;
                return new UserFunc(env, fe.params, fe.body);
            }
            if (expr instanceof TableExpr) {
                TableExpr te = (TableExpr) expr;
                LuaTable table = new LuaTable();
                int nextIdx = 1;
                for (TableEntry e : te.entries) {
                    Object k = e.key == null ? Integer.valueOf(nextIdx++) : evalExpr(e.key, env);
                    Object v = evalExpr(e.value, env);
                    table.set(k, v);
                }
                return table;
            }
            if (expr instanceof IndexExpr) {
                IndexExpr ie = (IndexExpr) expr;
                Object target = evalExpr(ie.target, env);
                Object key = evalExpr(ie.key, env);
                if (target instanceof LuaTable) {
                    return ((LuaTable) target).get(key);
                }
                if (target instanceof String && key instanceof String) {
                    Object strLib = globals.get("string");
                    if (strLib instanceof LuaTable) {
                        return ((LuaTable) strLib).get(key);
                    }
                }
                throw new IllegalArgumentException("Lua: 无法索引非表对象");
            }
            if (expr instanceof CallExpr) {
                CallExpr ce = (CallExpr) expr;
                List<Object> args = new ArrayList<Object>(ce.args.size() + 1);
                Object callee;
                if (ce.selfReceiver != null) {
                    Object selfVal = evalExpr(ce.selfReceiver, env);
                    args.add(selfVal);
                    Object fieldKey = evalExpr(((IndexExpr) ce.callee).key, env);
                    if (selfVal instanceof String) {
                        callee = ((LuaTable) globals.get("string")).get(fieldKey);
                    } else if (selfVal instanceof LuaTable) {
                        callee = ((LuaTable) selfVal).get(fieldKey);
                    } else {
                        throw new IllegalArgumentException("Lua: 无法调用方法: " + fieldKey);
                    }
                } else {
                    callee = evalExpr(ce.callee, env);
                }
                for (Expr arg : ce.args) {
                    args.add(evalExpr(arg, env));
                }
                require(callee instanceof LuaFunc, "Lua: 调用目标不是函数");
                return callFunc((LuaFunc) callee, args);
            }
            if (expr instanceof UnaryExpr) {
                UnaryExpr ue = (UnaryExpr) expr;
                Object val = evalExpr(ue.right, env);
                if ("not".equals(ue.op)) return Boolean.valueOf(!isTruthy(val));
                if ("-".equals(ue.op)) return Double.valueOf(finite(-asNumber(val)));
                if ("~".equals(ue.op)) return Double.valueOf((double) (~asLong(val)));
                if ("#".equals(ue.op)) {
                    if (val instanceof String) return Double.valueOf(((String) val).length());
                    if (val instanceof LuaTable) return Double.valueOf(((LuaTable) val).arrayLength());
                    throw new IllegalArgumentException("Lua: # 运算符仅支持字符串或表");
                }
            }
            if (expr instanceof BinaryExpr) {
                BinaryExpr be = (BinaryExpr) expr;
                if ("and".equals(be.op)) {
                    Object lv = evalExpr(be.left, env);
                    return isTruthy(lv) ? evalExpr(be.right, env) : lv;
                }
                if ("or".equals(be.op)) {
                    Object lv = evalExpr(be.left, env);
                    return isTruthy(lv) ? lv : evalExpr(be.right, env);
                }
                Object l = evalExpr(be.left, env);
                Object r = evalExpr(be.right, env);
                if ("..".equals(be.op)) {
                    String s = toLuaString(l) + toLuaString(r);
                    require(s.length() <= MAX_STRING_LEN, "Lua: 字符串拼接结果超过上限");
                    return s;
                }
                if ("==".equals(be.op)) return Boolean.valueOf(luaEquals(l, r));
                if ("~=".equals(be.op)) return Boolean.valueOf(!luaEquals(l, r));
                if ("<".equals(be.op)) return Boolean.valueOf(luaCompare(l, r) < 0);
                if ("<=".equals(be.op)) return Boolean.valueOf(luaCompare(l, r) <= 0);
                if (">".equals(be.op)) return Boolean.valueOf(luaCompare(l, r) > 0);
                if (">=".equals(be.op)) return Boolean.valueOf(luaCompare(l, r) >= 0);
                if ("&".equals(be.op)) return Double.valueOf((double) (asLong(l) & asLong(r)));
                if ("|".equals(be.op)) return Double.valueOf((double) (asLong(l) | asLong(r)));
                if ("~".equals(be.op)) return Double.valueOf((double) (asLong(l) ^ asLong(r)));
                if ("<<".equals(be.op)) return Double.valueOf((double) (asLong(l) << (int) asLong(r)));
                if (">>".equals(be.op)) return Double.valueOf((double) (asLong(l) >>> (int) asLong(r)));
                double ln = asNumber(l);
                double rn = asNumber(r);
                if ("+".equals(be.op)) return Double.valueOf(finite(ln + rn));
                if ("-".equals(be.op)) return Double.valueOf(finite(ln - rn));
                if ("*".equals(be.op)) return Double.valueOf(finite(ln * rn));
                if ("/".equals(be.op)) return Double.valueOf(finite(ln / rn));
                if ("//".equals(be.op)) return Double.valueOf(finite(Math.floor(ln / rn)));
                if ("%".equals(be.op)) return Double.valueOf(finite(ln - Math.floor(ln / rn) * rn));
            }
            throw new IllegalArgumentException("Lua: 不支持的表达式");
        }
    }

    // ==================== Safe Standard Libraries ====================

    private static Env createGlobals() {
        Env g = new Env(null);

        g.define("tonumber", (LuaFunc) (eval, args) -> {
            if (args.isEmpty() || args.get(0) == null) return null;
            Object v = args.get(0);
            int base = args.size() >= 2 && args.get(1) != null ? (int) asLong(args.get(1)) : 10;
            if (v instanceof Number && base == 10) return Double.valueOf(finite(((Number) v).doubleValue()));
            String s = toLuaString(v).trim();
            if (s.isEmpty()) return null;
            try {
                if (base != 10) {
                    require(base >= 2 && base <= 36, "Lua: tonumber 进制必须在 2..36");
                    return Double.valueOf((double) Long.parseLong(s, base));
                }
                if (s.startsWith("0x") || s.startsWith("0X")) {
                    return Double.valueOf((double) Long.parseLong(s.substring(2), 16));
                }
                return Double.valueOf(finite(Double.parseDouble(s)));
            } catch (NumberFormatException ex) {
                return null;
            }
        });
        g.define("tostring", (LuaFunc) (eval, args) -> args.isEmpty() ? "nil" : toLuaString(args.get(0)));
        g.define("type", (LuaFunc) (eval, args) -> {
            Object v = args.isEmpty() ? null : args.get(0);
            if (v == null) return "nil";
            if (v instanceof Boolean) return "boolean";
            if (v instanceof Number) return "number";
            if (v instanceof String) return "string";
            if (v instanceof LuaTable) return "table";
            if (v instanceof LuaFunc) return "function";
            return "userdata";
        });
        g.define("pairs", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty() && args.get(0) instanceof LuaTable, "Lua: pairs 需要 table 参数");
            List<Object[]> list = new ArrayList<Object[]>();
            for (Map.Entry<Object, Object> e : ((LuaTable) args.get(0)).entries.entrySet()) {
                Object k = e.getKey() instanceof Integer ? Double.valueOf(((Integer) e.getKey()).doubleValue()) : e.getKey();
                list.add(new Object[]{k, e.getValue()});
            }
            return new IterDescriptor(list);
        });
        g.define("ipairs", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty() && args.get(0) instanceof LuaTable, "Lua: ipairs 需要 table 参数");
            LuaTable t = (LuaTable) args.get(0);
            List<Object[]> list = new ArrayList<Object[]>();
            int len = t.arrayLength();
            for (int i = 1; i <= len; i++) {
                list.add(new Object[]{Double.valueOf(i), t.get(i)});
            }
            return new IterDescriptor(list);
        });
        g.define("error", (LuaFunc) (eval, args) -> {
            throw new IllegalArgumentException(args.isEmpty() ? "Lua error" : toLuaString(args.get(0)));
        });
        g.define("assert", (LuaFunc) (eval, args) -> {
            if (args.isEmpty() || !isTruthy(args.get(0))) {
                String msg = args.size() >= 2 ? toLuaString(args.get(1)) : "assertion failed";
                throw new IllegalArgumentException("Lua: " + msg);
            }
            return args.get(0);
        });

        g.define("bit", createBitLib());
        g.define("string", createStringLib());
        g.define("math", createMathLib());
        g.define("table", createTableLib());
        g.define("json", createJsonLib());
        return g;
    }

    private static LuaTable createBitLib() {
        LuaTable bit = new LuaTable();
        bit.set("band", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.band 需要 2 个参数");
            long res = asLong(args.get(0));
            for (int i = 1; i < args.size(); i++) res &= asLong(args.get(i));
            return Double.valueOf((double) res);
        });
        bit.set("bor", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.bor 需要 2 个参数");
            long res = asLong(args.get(0));
            for (int i = 1; i < args.size(); i++) res |= asLong(args.get(i));
            return Double.valueOf((double) res);
        });
        bit.set("bxor", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.bxor 需要 2 个参数");
            long res = asLong(args.get(0));
            for (int i = 1; i < args.size(); i++) res ^= asLong(args.get(i));
            return Double.valueOf((double) res);
        });
        bit.set("bnot", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "bit.bnot 需要 1 个参数");
            return Double.valueOf((double) (~asLong(args.get(0))));
        });
        bit.set("lshift", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.lshift 需要 2 个参数");
            return Double.valueOf((double) (asLong(args.get(0)) << (int) asLong(args.get(1))));
        });
        bit.set("rshift", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.rshift 需要 2 个参数");
            return Double.valueOf((double) (asLong(args.get(0)) >>> (int) asLong(args.get(1))));
        });
        bit.set("getbit", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.getbit 需要 (val, bitIndex)");
            int shift = (int) asLong(args.get(1));
            require(shift >= 0 && shift <= 63, "bit.getbit bitIndex 必须在 0..63");
            return Double.valueOf((double) ((asLong(args.get(0)) >>> shift) & 1L));
        });

        // Multi-byte integer & float decoders (1-based start index)
        bit.set("uint8", (LuaFunc) (eval, args) -> Double.valueOf(readBytes(args, 1)[0] & 0xFF));
        bit.set("int8", (LuaFunc) (eval, args) -> Double.valueOf(readBytes(args, 1)[0]));
        bit.set("uint16be", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 2)).order(ByteOrder.BIG_ENDIAN).getShort() & 0xFFFF));
        bit.set("uint16le", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 2)).order(ByteOrder.LITTLE_ENDIAN).getShort() & 0xFFFF));
        bit.set("int16be", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 2)).order(ByteOrder.BIG_ENDIAN).getShort()));
        bit.set("int16le", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 2)).order(ByteOrder.LITTLE_ENDIAN).getShort()));
        bit.set("uint32be", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 4)).order(ByteOrder.BIG_ENDIAN).getInt() & 0xFFFFFFFFL));
        bit.set("uint32le", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 4)).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL));
        bit.set("int32be", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 4)).order(ByteOrder.BIG_ENDIAN).getInt()));
        bit.set("int32le", (LuaFunc) (eval, args) -> Double.valueOf(ByteBuffer.wrap(readBytes(args, 4)).order(ByteOrder.LITTLE_ENDIAN).getInt()));
        bit.set("float32be", (LuaFunc) (eval, args) -> Float.valueOf(finiteFloat(ByteBuffer.wrap(readBytes(args, 4)).order(ByteOrder.BIG_ENDIAN).getFloat())));
        bit.set("float32le", (LuaFunc) (eval, args) -> Float.valueOf(finiteFloat(ByteBuffer.wrap(readBytes(args, 4)).order(ByteOrder.LITTLE_ENDIAN).getFloat())));
        bit.set("float32badc", (LuaFunc) (eval, args) -> {
            byte[] b = readBytes(args, 4);
            byte[] reordered = new byte[]{b[1], b[0], b[3], b[2]};
            return Float.valueOf(finiteFloat(ByteBuffer.wrap(reordered).order(ByteOrder.BIG_ENDIAN).getFloat()));
        });
        bit.set("float32cdab", (LuaFunc) (eval, args) -> {
            byte[] b = readBytes(args, 4);
            byte[] reordered = new byte[]{b[2], b[3], b[0], b[1]};
            return Float.valueOf(finiteFloat(ByteBuffer.wrap(reordered).order(ByteOrder.BIG_ENDIAN).getFloat()));
        });

        // Tag-rule helpers (1-based Lua indices)
        bit.set("bytesMatch", (LuaFunc) (eval, args) -> {
            require(args.size() >= 3 && args.get(0) instanceof LuaTable && args.get(2) instanceof LuaTable,
                    "bit.bytesMatch 需要 (bytes, pos, pattern)");
            LuaTable bytesTbl = (LuaTable) args.get(0);
            int pos = (int) asLong(args.get(1));
            LuaTable pat = (LuaTable) args.get(2);
            return Boolean.valueOf(bytesMatchAt(bytesTbl, pos, pat));
        });
        bit.set("findBytes", (LuaFunc) (eval, args) -> {
            require(args.size() >= 3 && args.get(0) instanceof LuaTable && args.get(2) instanceof LuaTable,
                    "bit.findBytes 需要 (bytes, startPos, pattern)");
            LuaTable bytesTbl = (LuaTable) args.get(0);
            int start = (int) asLong(args.get(1));
            LuaTable pat = (LuaTable) args.get(2);
            int len = bytesTbl.arrayLength();
            int patLen = pat.arrayLength();
            if (start < 1 || patLen <= 0) return null;
            for (int at = start; at + patLen - 1 <= len; at++) {
                if (bytesMatchAt(bytesTbl, at, pat)) return Double.valueOf(at);
            }
            return null;
        });
        bit.set("isAutoSep", (LuaFunc) (eval, args) -> {
            if (args.isEmpty() || args.get(0) == null) return Boolean.FALSE;
            int b = (int) asLong(args.get(0));
            return Boolean.valueOf(b == ',' || b == ';' || b == '\t' || b == ' ');
        });
        bit.set("findAutoSep", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2 && args.get(0) instanceof LuaTable, "bit.findAutoSep 需要 (bytes, startPos)");
            LuaTable bytesTbl = (LuaTable) args.get(0);
            int start = (int) asLong(args.get(1));
            int len = bytesTbl.arrayLength();
            if (start < 1) return null;
            for (int at = start; at <= len; at++) {
                int b = (int) asLong(bytesTbl.get(at));
                if (b == ',' || b == ';' || b == '\t' || b == ' ') return Double.valueOf(at);
            }
            return null;
        });
        bit.set("sliceBytes", (LuaFunc) (eval, args) -> {
            require(args.size() >= 3 && args.get(0) instanceof LuaTable, "bit.sliceBytes 需要 (bytes, startPos, endPos)");
            LuaTable src = (LuaTable) args.get(0);
            int start = (int) asLong(args.get(1));
            int end = (int) asLong(args.get(2));
            LuaTable out = new LuaTable();
            if (start < 1 || end < start || end > src.arrayLength()) return out;
            int outIdx = 1;
            for (int i = start; i <= end; i++) {
                out.set(outIdx++, src.get(i));
            }
            return out;
        });
        bit.set("sliceStr", (LuaFunc) (eval, args) -> {
            require(args.size() >= 3 && args.get(0) instanceof LuaTable, "bit.sliceStr 需要 (bytes, startPos, endPos)");
            LuaTable src = (LuaTable) args.get(0);
            int start = (int) asLong(args.get(1));
            int end = (int) asLong(args.get(2));
            if (end < start) return "";
            require(start >= 1 && end <= src.arrayLength(), "Truncated frame");
            byte[] slice = new byte[end - start + 1];
            for (int i = start; i <= end; i++) {
                slice[i - start] = (byte) (asLong(src.get(i)) & 0xFF);
            }
            return new String(slice, StandardCharsets.UTF_8);
        });
        bit.set("readInt", (LuaFunc) (eval, args) -> {
            require(args.size() >= 3 && args.get(0) instanceof LuaTable, "bit.readInt 需要 (bytes, pos, width [, order, signed])");
            int width = (int) asLong(args.get(2));
            require(width >= 1 && width <= 8, "Integer width must be 1..8");
            byte[] data = readBytesAt((LuaTable) args.get(0), (int) asLong(args.get(1)), width);
            String order = args.size() >= 4 && args.get(3) != null ? toLuaString(args.get(3)).trim() : "";
            boolean signed = args.size() >= 5 && isTruthy(args.get(4));
            if (!order.isEmpty()) {
                data = reorderBytes(data, order);
            }
            return signed ? new BigInteger(data) : new BigInteger(1, data);
        });
        bit.set("parseNumber", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "bit.parseNumber 需要字符串");
            try {
                return new BigDecimal(toLuaString(args.get(0)).trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Invalid numeric token: " + toLuaString(args.get(0)));
            }
        });
        bit.set("mulScale", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "bit.mulScale 需要 (value, scale)");
            Object value = args.get(0);
            require(value instanceof Number, "Scale requires number");
            return new BigDecimal(value.toString()).multiply(new BigDecimal(toLuaString(args.get(1)).trim()));
        });
        bit.set("parseGps", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "bit.parseGps 需要坐标文本");
            String[] coords = toLuaString(args.get(0)).split(",", -1);
            require(coords.length == 2 || coords.length == 4, "GPS requires lat,lon or lat,N/S,lon,E/W");
            LuaTable gps = new LuaTable();
            if (coords.length == 2) {
                gps.set("lat", new BigDecimal(coords[0].trim()));
                gps.set("lon", new BigDecimal(coords[1].trim()));
            } else {
                BigDecimal lat = new BigDecimal(coords[0].trim());
                String ns = coords[1].trim().toUpperCase(Locale.ROOT);
                BigDecimal lon = new BigDecimal(coords[2].trim());
                String ew = coords[3].trim().toUpperCase(Locale.ROOT);
                require(("N".equals(ns) || "S".equals(ns)) && ("E".equals(ew) || "W".equals(ew)),
                        "GPS hemisphere must be N/S and E/W");
                if ("S".equals(ns)) lat = lat.negate();
                if ("W".equals(ew)) lon = lon.negate();
                gps.set("lat", lat);
                gps.set("lon", lon);
            }
            return gps;
        });

        // CRC helpers (optional 1-based start, end inclusive)
        bit.set("crc16", (LuaFunc) (eval, args) -> Double.valueOf(computeCrc16(sliceBytes(args))));
        bit.set("crc8", (LuaFunc) (eval, args) -> Double.valueOf(computeCrc8(sliceBytes(args))));

        // Hex conversion & packers
        bit.set("tohex", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "bit.tohex 需要参数");
            Object first = args.get(0);
            if (first instanceof LuaTable) {
                return bytesToHex(luaTableToByteArray((LuaTable) first));
            }
            long val = asLong(first);
            int width = args.size() >= 2 && args.get(1) != null ? (int) asLong(args.get(1)) : 1;
            require(width >= 1 && width <= 8, "bit.tohex 字节宽度必须在 1..8");
            long mask = width == 8 ? -1L : ((1L << (width * 8)) - 1L);
            String fmt = "%0" + (width * 2) + "X";
            return String.format(Locale.ROOT, fmt, val & mask);
        });
        bit.set("fromhex", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "bit.fromhex 需要十六进制字符串");
            return byteArrayToLuaTable(IotSandboxCodecRunner.unhex(toLuaString(args.get(0))));
        });
        bit.set("packUint8", (LuaFunc) (eval, args) -> byteArrayToLuaTable(new byte[]{(byte) (asLong(args.get(0)) & 0xFF)}));
        bit.set("packInt8", (LuaFunc) (eval, args) -> byteArrayToLuaTable(new byte[]{(byte) asLong(args.get(0))}));
        bit.set("packUint16be", (LuaFunc) (eval, args) -> packBuffer(2, ByteOrder.BIG_ENDIAN, buf -> buf.putShort((short) asLong(args.get(0)))));
        bit.set("packUint16le", (LuaFunc) (eval, args) -> packBuffer(2, ByteOrder.LITTLE_ENDIAN, buf -> buf.putShort((short) asLong(args.get(0)))));
        bit.set("packInt16be", (LuaFunc) (eval, args) -> packBuffer(2, ByteOrder.BIG_ENDIAN, buf -> buf.putShort((short) asLong(args.get(0)))));
        bit.set("packInt16le", (LuaFunc) (eval, args) -> packBuffer(2, ByteOrder.LITTLE_ENDIAN, buf -> buf.putShort((short) asLong(args.get(0)))));
        bit.set("packUint32be", (LuaFunc) (eval, args) -> packBuffer(4, ByteOrder.BIG_ENDIAN, buf -> buf.putInt((int) asLong(args.get(0)))));
        bit.set("packUint32le", (LuaFunc) (eval, args) -> packBuffer(4, ByteOrder.LITTLE_ENDIAN, buf -> buf.putInt((int) asLong(args.get(0)))));
        bit.set("packFloat32be", (LuaFunc) (eval, args) -> packBuffer(4, ByteOrder.BIG_ENDIAN, buf -> buf.putFloat((float) asNumber(args.get(0)))));
        bit.set("packFloat32le", (LuaFunc) (eval, args) -> packBuffer(4, ByteOrder.LITTLE_ENDIAN, buf -> buf.putFloat((float) asNumber(args.get(0)))));
        return bit;
    }

    private interface BufWriter {
        void write(ByteBuffer buf);
    }

    private static LuaTable packBuffer(int size, ByteOrder order, BufWriter writer) {
        ByteBuffer buf = ByteBuffer.allocate(size).order(order);
        writer.write(buf);
        return byteArrayToLuaTable(buf.array());
    }

    private static byte[] readBytes(List<Object> args, int width) {
        require(args.size() >= 1 && args.get(0) instanceof LuaTable, "bit.* 需要字节数组 bytes");
        LuaTable table = (LuaTable) args.get(0);
        int start = args.size() >= 2 && args.get(1) != null ? (int) asLong(args.get(1)) : 1;
        require(start >= 1 && start + width - 1 <= table.arrayLength(),
                "Lua: 字节读取越界（start=" + start + ", width=" + width + ", len=" + table.arrayLength() + "）");
        byte[] out = new byte[width];
        for (int i = 0; i < width; i++) {
            out[i] = (byte) (asLong(table.get(start + i)) & 0xFF);
        }
        return out;
    }

    private static byte[] sliceBytes(List<Object> args) {
        require(args.size() >= 1 && args.get(0) instanceof LuaTable, "bit.crc* 需要字节数组 bytes");
        LuaTable table = (LuaTable) args.get(0);
        int len = table.arrayLength();
        int start = args.size() >= 2 && args.get(1) != null ? (int) asLong(args.get(1)) : 1;
        int end = args.size() >= 3 && args.get(2) != null ? (int) asLong(args.get(2)) : len;
        if (start < 0) start = len + start + 1;
        if (end < 0) end = len + end + 1;
        require(start >= 1 && end <= len && start <= end, "Lua: CRC 字节区间越界");
        byte[] out = new byte[end - start + 1];
        for (int i = start; i <= end; i++) {
            out[i - start] = (byte) (asLong(table.get(i)) & 0xFF);
        }
        return out;
    }

    private static int computeCrc16(byte[] data) {
        int crc = 0xFFFF;
        for (byte value : data) {
            crc ^= value & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 1) == 1 ? (crc >>> 1) ^ 0xA001 : crc >>> 1;
            }
        }
        return crc & 0xFFFF;
    }

    private static int computeCrc8(byte[] data) {
        int crc = 0;
        for (byte value : data) {
            crc ^= value & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x80) != 0 ? ((crc << 1) ^ 0x07) & 0xFF : (crc << 1) & 0xFF;
            }
        }
        return crc & 0xFF;
    }

    private static LuaTable createStringLib() {
        LuaTable str = new LuaTable();
        str.set("sub", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "string.sub 需要 (s, i [, j])");
            String s = toLuaString(args.get(0));
            int len = s.length();
            int i = (int) asLong(args.get(1));
            int j = args.size() >= 3 && args.get(2) != null ? (int) asLong(args.get(2)) : len;
            if (i < 0) i = len + i + 1;
            if (j < 0) j = len + j + 1;
            if (i < 1) i = 1;
            if (j > len) j = len;
            return j < i ? "" : s.substring(i - 1, j);
        });
        str.set("len", (LuaFunc) (eval, args) -> Double.valueOf(args.isEmpty() ? 0 : toLuaString(args.get(0)).length()));
        str.set("upper", (LuaFunc) (eval, args) -> args.isEmpty() ? "" : toLuaString(args.get(0)).toUpperCase(Locale.ROOT));
        str.set("lower", (LuaFunc) (eval, args) -> args.isEmpty() ? "" : toLuaString(args.get(0)).toLowerCase(Locale.ROOT));
        str.set("trim", (LuaFunc) (eval, args) -> args.isEmpty() ? "" : toLuaString(args.get(0)).trim());
        str.set("byte", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "string.byte 需要字符串");
            String s = toLuaString(args.get(0));
            int idx = args.size() >= 2 && args.get(1) != null ? (int) asLong(args.get(1)) : 1;
            if (idx < 1 || idx > s.length()) return null;
            return Double.valueOf(s.charAt(idx - 1) & 0xFF);
        });
        str.set("char", (LuaFunc) (eval, args) -> {
            StringBuilder sb = new StringBuilder();
            for (Object arg : args) {
                sb.append((char) ((int) asLong(arg) & 0xFF));
            }
            return sb.toString();
        });
        str.set("find", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "string.find 需要 (s, needle)");
            String s = toLuaString(args.get(0));
            String needle = toLuaString(args.get(1));
            int init = args.size() >= 3 && args.get(2) != null ? Math.max(1, (int) asLong(args.get(2))) : 1;
            int idx = s.indexOf(needle, init - 1);
            return idx < 0 ? null : Double.valueOf(idx + 1);
        });
        str.set("split", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "string.split 需要 (s, sep)");
            String s = toLuaString(args.get(0));
            String sep = toLuaString(args.get(1));
            LuaTable res = new LuaTable();
            if (sep.isEmpty()) {
                res.set(1, s);
                return res;
            }
            int idx = 1;
            int from = 0;
            while (true) {
                int hit = s.indexOf(sep, from);
                if (hit < 0) {
                    res.set(idx, s.substring(from));
                    break;
                }
                res.set(idx++, s.substring(from, hit));
                from = hit + sep.length();
            }
            return res;
        });
        str.set("startsWith", (LuaFunc) (eval, args) -> Boolean.valueOf(args.size() >= 2 && toLuaString(args.get(0)).startsWith(toLuaString(args.get(1)))));
        str.set("endsWith", (LuaFunc) (eval, args) -> Boolean.valueOf(args.size() >= 2 && toLuaString(args.get(0)).endsWith(toLuaString(args.get(1)))));
        str.set("format", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "string.format 需要格式模板");
            String fmt = toLuaString(args.get(0));
            Matcher m = SAFE_FMT.matcher(fmt);
            StringBuffer sb = new StringBuffer();
            int argIdx = 1;
            while (m.find()) {
                String spec = m.group(1);
                String conv = m.group(2);
                if ("%".equals(conv)) {
                    m.appendReplacement(sb, "%");
                    continue;
                }
                require(argIdx < args.size(), "string.format 参数不足");
                Object val = args.get(argIdx++);
                String formatted;
                if ("d".equals(conv)) formatted = String.format(Locale.ROOT, "%" + spec + "d", asLong(val));
                else if ("x".equals(conv)) formatted = String.format(Locale.ROOT, "%" + spec + "x", asLong(val));
                else if ("X".equals(conv)) formatted = String.format(Locale.ROOT, "%" + spec + "X", asLong(val));
                else if ("f".equals(conv)) formatted = String.format(Locale.ROOT, "%" + spec + "f", asNumber(val));
                else formatted = toLuaString(val);
                m.appendReplacement(sb, Matcher.quoteReplacement(formatted));
            }
            m.appendTail(sb);
            require(sb.length() <= MAX_STRING_LEN, "Lua: 格式化字符串超过上限");
            return sb.toString();
        });
        return str;
    }

    private static LuaTable createMathLib() {
        LuaTable math = new LuaTable();
        math.set("floor", (LuaFunc) (eval, args) -> Double.valueOf(Math.floor(asNumber(args.get(0)))));
        math.set("ceil", (LuaFunc) (eval, args) -> Double.valueOf(Math.ceil(asNumber(args.get(0)))));
        math.set("abs", (LuaFunc) (eval, args) -> Double.valueOf(Math.abs(asNumber(args.get(0)))));
        math.set("sqrt", (LuaFunc) (eval, args) -> Double.valueOf(finite(Math.sqrt(asNumber(args.get(0))))));
        math.set("pow", (LuaFunc) (eval, args) -> Double.valueOf(finite(Math.pow(asNumber(args.get(0)), asNumber(args.get(1))))));
        math.set("min", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "math.min 需要至少 1 个参数");
            double v = asNumber(args.get(0));
            for (int i = 1; i < args.size(); i++) v = Math.min(v, asNumber(args.get(i)));
            return Double.valueOf(v);
        });
        math.set("max", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "math.max 需要至少 1 个参数");
            double v = asNumber(args.get(0));
            for (int i = 1; i < args.size(); i++) v = Math.max(v, asNumber(args.get(i)));
            return Double.valueOf(v);
        });
        math.set("round", (LuaFunc) (eval, args) -> {
            double v = asNumber(args.get(0));
            int decimals = args.size() >= 2 && args.get(1) != null ? Math.max(0, Math.min(8, (int) asLong(args.get(1)))) : 0;
            return Double.valueOf(BigDecimal.valueOf(v).setScale(decimals, RoundingMode.HALF_UP).doubleValue());
        });
        return math;
    }

    private static LuaTable createTableLib() {
        LuaTable tbl = new LuaTable();
        tbl.set("insert", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2 && args.get(0) instanceof LuaTable, "table.insert 需要 (t, val) 或 (t, pos, val)");
            LuaTable t = (LuaTable) args.get(0);
            int len = t.arrayLength();
            if (args.size() == 2) {
                t.set(len + 1, args.get(1));
            } else {
                int pos = (int) asLong(args.get(1));
                require(pos >= 1 && pos <= len + 1, "table.insert 位置越界");
                for (int i = len; i >= pos; i--) {
                    t.set(i + 1, t.get(i));
                }
                t.set(pos, args.get(2));
            }
            return null;
        });
        tbl.set("append", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2 && args.get(0) instanceof LuaTable && args.get(1) instanceof LuaTable,
                    "table.append 需要两个 table 参数");
            LuaTable dst = (LuaTable) args.get(0);
            LuaTable src = (LuaTable) args.get(1);
            int srcLen = src.arrayLength();
            int dstLen = dst.arrayLength();
            for (int i = 1; i <= srcLen; i++) {
                dst.set(dstLen + i, src.get(i));
            }
            return dst;
        });
        tbl.set("concat", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty() && args.get(0) instanceof LuaTable, "table.concat 需要 table 参数");
            LuaTable t = (LuaTable) args.get(0);
            String sep = args.size() >= 2 && args.get(1) != null ? toLuaString(args.get(1)) : "";
            StringBuilder sb = new StringBuilder();
            int len = t.arrayLength();
            for (int i = 1; i <= len; i++) {
                if (i > 1) sb.append(sep);
                sb.append(toLuaString(t.get(i)));
                require(sb.length() <= MAX_STRING_LEN, "Lua: table.concat 结果超过上限");
            }
            return sb.toString();
        });
        return tbl;
    }

    private static LuaTable createJsonLib() {
        LuaTable json = new LuaTable();
        json.set("decode", (LuaFunc) (eval, args) -> {
            require(!args.isEmpty(), "json.decode 需要 JSON 字符串");
            String raw = toLuaString(args.get(0));
            require(raw.length() <= MAX_STRING_LEN, "JSON 输入过长");
            IotSandboxCodecRunner.boundedJson(raw);
            Object parsed = JSONUtil.parse(raw);
            return fromJavaValue(parsed, 0);
        });
        json.set("getPath", (LuaFunc) (eval, args) -> {
            require(args.size() >= 2, "json.getPath 需要 (obj, path)");
            Object current = args.get(0);
            String path = toLuaString(args.get(1)).trim();
            if (path.startsWith("$.")) path = path.substring(2);
            require(path.matches("[A-Za-z0-9_-]+(?:\\[\\d{1,6}\\]|\\.[A-Za-z0-9_-]+)*"), "Invalid JSON path");
            int idx = 0;
            while (idx < path.length() && current != null) {
                if (path.charAt(idx) == '.') {
                    idx++;
                    continue;
                }
                if (path.charAt(idx) == '[') {
                    int close = path.indexOf(']', idx);
                    int arrIdx = Integer.parseInt(path.substring(idx + 1, close));
                    if (!(current instanceof LuaTable)) return null;
                    current = ((LuaTable) current).get(arrIdx + 1); // JSON 0-based -> Lua 1-based
                    idx = close + 1;
                } else {
                    int end = idx;
                    while (end < path.length() && path.charAt(end) != '.' && path.charAt(end) != '[') end++;
                    String key = path.substring(idx, end);
                    if (!(current instanceof LuaTable)) return null;
                    current = ((LuaTable) current).get(key);
                    idx = end;
                }
            }
            return current;
        });
        json.set("encode", (LuaFunc) (eval, args) -> {
            Object val = args.isEmpty() ? null : args.get(0);
            String out = JSONUtil.toJsonStr(toJavaValue(val, 0));
            require(out.length() <= MAX_STRING_LEN, "JSON 输出过长");
            return out;
        });
        return json;
    }

    // ==================== Conversion Helpers ====================

    private static LuaTable byteArrayToLuaTable(byte[] bytes) {
        LuaTable table = new LuaTable();
        for (int i = 0; i < bytes.length; i++) {
            table.set(i + 1, Double.valueOf(bytes[i] & 0xFF));
        }
        return table;
    }

    private static byte[] luaTableToByteArray(LuaTable table) {
        int len = table.arrayLength();
        byte[] out = new byte[len];
        for (int i = 1; i <= len; i++) {
            out[i - 1] = (byte) (asLong(table.get(i)) & 0xFF);
        }
        return out;
    }

    private static Object fromJavaValue(Object value, int depth) {
        require(depth <= 48, "JSON 嵌套层级过深");
        if (value == null || JSONUtil.isNull(value)) return null;
        if (value instanceof Boolean || value instanceof String) return value;
        if (value instanceof Integer || value instanceof Long || value instanceof BigInteger || value instanceof BigDecimal) {
            return value;
        }
        if (value instanceof Float) {
            return Float.valueOf(finiteFloat((Float) value));
        }
        if (value instanceof Number) return Double.valueOf(finite(((Number) value).doubleValue()));
        if (value instanceof JSONObject) {
            LuaTable t = new LuaTable();
            JSONObject obj = (JSONObject) value;
            for (String key : obj.keySet()) {
                t.set(key, fromJavaValue(obj.get(key), depth + 1));
            }
            return t;
        }
        if (value instanceof Map) {
            LuaTable t = new LuaTable();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                t.set(String.valueOf(entry.getKey()), fromJavaValue(entry.getValue(), depth + 1));
            }
            return t;
        }
        if (value instanceof JSONArray) {
            LuaTable t = new LuaTable();
            JSONArray arr = (JSONArray) value;
            for (int i = 0; i < arr.size(); i++) {
                t.set(i + 1, fromJavaValue(arr.get(i), depth + 1));
            }
            return t;
        }
        if (value instanceof List) {
            LuaTable t = new LuaTable();
            List<?> list = (List<?>) value;
            for (int i = 0; i < list.size(); i++) {
                t.set(i + 1, fromJavaValue(list.get(i), depth + 1));
            }
            return t;
        }
        return String.valueOf(value);
    }

    private static Object toJavaValue(Object value, int depth) {
        require(depth <= 48, "Lua 输出嵌套层级过深");
        if (value == null || value instanceof Boolean || value instanceof String || value instanceof Number) {
            return value;
        }
        if (value instanceof LuaTable) {
            LuaTable table = (LuaTable) value;
            if (depth > 0 && table.size() > 0 && table.isPureArray()) {
                List<Object> list = new ArrayList<Object>(table.arrayLength());
                for (int i = 1; i <= table.arrayLength(); i++) {
                    list.add(toJavaValue(table.get(i), depth + 1));
                }
                return list;
            }
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            for (Map.Entry<Object, Object> entry : table.entries.entrySet()) {
                map.put(String.valueOf(entry.getKey()), toJavaValue(entry.getValue(), depth + 1));
            }
            return map;
        }
        return toLuaString(value);
    }

    private static String bytesToHex(byte[] data) {
        char[] chars = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xFF;
            chars[i * 2] = HEX_CHARS[v >>> 4];
            chars[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return new String(chars);
    }

    private static boolean isTruthy(Object value) {
        return value != null && !Boolean.FALSE.equals(value);
    }

    private static boolean bytesMatchAt(LuaTable bytesTbl, int pos, LuaTable pat) {
        int patLen = pat.arrayLength();
        if (pos < 1 || patLen <= 0 || pos + patLen - 1 > bytesTbl.arrayLength()) {
            return false;
        }
        for (int i = 1; i <= patLen; i++) {
            int actual = (int) asLong(bytesTbl.get(pos + i - 1)) & 0xFF;
            int expected = (int) asLong(pat.get(i)) & 0xFF;
            if (actual != expected) return false;
        }
        return true;
    }

    private static byte[] readBytesAt(LuaTable table, int start, int width) {
        require(start >= 1 && start + width - 1 <= table.arrayLength(),
                "Lua: 字节读取越界（start=" + start + ", width=" + width + ", len=" + table.arrayLength() + "）");
        byte[] out = new byte[width];
        for (int i = 0; i < width; i++) {
            out[i] = (byte) (asLong(table.get(start + i)) & 0xFF);
        }
        return out;
    }

    private static byte[] reorderBytes(byte[] raw, String order) {
        int width = raw.length;
        String forward = "ABCDEFGH".substring(0, width);
        String reverse = new StringBuilder(forward).reverse().toString();
        if (order.equals(forward)) {
            return raw;
        }
        if (order.equals(reverse)) {
            byte[] out = new byte[width];
            for (int i = 0; i < width; i++) {
                out[i] = raw[width - 1 - i];
            }
            return out;
        }
        if (width == 4 && "BADC".equals(order)) {
            return new byte[]{raw[1], raw[0], raw[3], raw[2]};
        }
        if (width == 4 && "CDAB".equals(order)) {
            return new byte[]{raw[2], raw[3], raw[0], raw[1]};
        }
        throw new IllegalArgumentException("Invalid byte order: " + order);
    }

    private static float finiteFloat(float value) {
        require(Float.isFinite(value), "Lua: 出现非有限数值 (NaN/Infinity)");
        return value;
    }

    private static double finite(double value) {
        require(Double.isFinite(value), "Lua: 出现非有限数值 (NaN/Infinity)");
        return value;
    }

    private static double asNumber(Object value) {
        require(value != null, "Lua: 期望数值，实际为 nil");
        if (value instanceof Number) return finite(((Number) value).doubleValue());
        if (value instanceof String) {
            String s = ((String) value).trim();
            if (s.startsWith("0x") || s.startsWith("0X")) {
                return (double) Long.parseLong(s.substring(2), 16);
            }
            return finite(Double.parseDouble(s));
        }
        throw new IllegalArgumentException("Lua: 无法转为数值: " + value);
    }

    private static long asLong(Object value) {
        return (long) asNumber(value);
    }

    private static String toLuaString(Object value) {
        if (value == null) return "nil";
        if (value instanceof Double) {
            double d = (Double) value;
            if (Double.isFinite(d) && d == Math.rint(d) && Math.abs(d) < 1e15) {
                return Long.toString((long) d);
            }
        }
        return String.valueOf(value);
    }

    private static boolean luaEquals(Object a, Object b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        if (a instanceof Number && b instanceof Number) {
            return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        }
        return a.equals(b);
    }

    private static int luaCompare(Object a, Object b) {
        if (a instanceof Number && b instanceof Number) {
            return Double.compare(((Number) a).doubleValue(), ((Number) b).doubleValue());
        }
        if (a instanceof String && b instanceof String) {
            return ((String) a).compareTo((String) b);
        }
        throw new IllegalArgumentException("Lua: 无法比较不同类型的值");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
