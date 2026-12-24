import Foundation

/// JSON as kotlinx.serialization's `JsonElement` holds it, read and written the way it does both.
///
/// A smart-list rule may hold parts this build cannot read, and they have to go back to disk as
/// Android would put them. `JSONDecoder` loses key order and the spelling of numbers, and refuses
/// things kotlinx accepts (a word with no quotes), so it cannot be used for that. Every behaviour
/// here is pinned by conformance/meta/filters*.json, which Kotlin writes.
public indirect enum KotlinElement: Equatable, Sendable {
    case object([KotlinMember])
    case array([KotlinElement])
    case string(String)
    /// A literal with no quotes (a number, `true`, or any other word) exactly as it was written.
    case bare(String)
    case null

    public subscript(key: String) -> KotlinElement? {
        if case let .object(members) = self { return members.first { $0.key.unicodeScalars.elementsEqual(key.unicodeScalars) }?.value }
        return nil
    }

    /// `JsonPrimitive.content`: the text of a string or of a bare literal.
    var content: String? {
        switch self {
        case let .string(s), let .bare(s): return s
        default: return nil
        }
    }

    // MARK: writing

    /// Compact, in insertion order, with a bare literal re-spelled the way `JsonLiteralSerializer`
    /// re-spells it: a whole number, else an unsigned one, else a double as the JVM prints it, else
    /// `true` or `false`, else a quoted string.
    public func text() -> String {
        switch self {
        case let .object(members): return "{" + members.map { JSONText.quote($0.key) + ":" + $0.value.text() }.joined(separator: ",") + "}"
        case let .array(items): return "[" + items.map { $0.text() }.joined(separator: ",") + "]"
        case let .string(s): return JSONText.quote(s)
        case let .bare(s): return Self.respell(s)
        case .null: return "null"
        }
    }

    private static func respell(_ s: String) -> String {
        if let i = Int64(s) { return String(i) }
        if let u = UInt64(s) { return String(u) }
        if let d = JavaNumber.double(s) {
            // Kotlin throws rather than write NaN or Infinity; kept as written, so nothing is lost.
            return d.isFinite ? KotlinJSON.javaDouble(d) : s
        }
        if s == "true" || s == "false" { return s }
        return JSONText.quote(s)
    }

    // MARK: reading

    /// Nil where kotlinx would refuse the whole text.
    public static func parse(_ text: String) -> KotlinElement? {
        var p = KotlinLexer(text)
        guard let v = p.value(depth: 0) else { return nil }
        p.skipSpace()
        return p.atEnd ? v : nil
    }
}

public struct KotlinMember: Equatable, Sendable {
    public var key: String
    public var value: KotlinElement
    public init(_ key: String, _ value: KotlinElement) { self.key = key; self.value = value }
}

/// `Json { }`'s reader, not lenient: keys and strings are quoted, no trailing commas, no comments —
/// but any run of ordinary characters stands as a value.
private struct KotlinLexer {
    let s: [Unicode.Scalar]
    var i = 0
    init(_ text: String) { s = Array(text.unicodeScalars) }
    var atEnd: Bool { i >= s.count }

    static func isSpace(_ c: Unicode.Scalar) -> Bool { c == " " || c == "\t" || c == "\n" || c == "\r" }
    /// A character a bare literal is made of: not punctuation, not space, not a control character.
    static func isWord(_ c: Unicode.Scalar) -> Bool {
        if c.value <= 0x20 { return false }
        switch c { case "{", "}", "[", "]", ":", ",", "\"", "\\": return false; default: return true }
    }

    mutating func skipSpace() { while i < s.count, Self.isSpace(s[i]) { i += 1 } }

    mutating func take(_ c: Unicode.Scalar) -> Bool {
        skipSpace()
        if i < s.count, s[i] == c { i += 1; return true }
        return false
    }

    mutating func value(depth: Int) -> KotlinElement? {
        skipSpace()
        guard i < s.count, depth < 500 else { return nil }
        switch s[i] {
        case "\"": return string().map { .string($0) }
        case "{":
            i += 1
            var members: [KotlinMember] = []
            var at: [[UInt32]: Int] = [:]
            if take("}") { return .object(members) }
            while true {
                skipSpace()
                guard let k = string(), take(":"), let v = value(depth: depth + 1) else { return nil }
                // A repeated key keeps its first place and its last value, as a LinkedHashMap does.
                let exact = k.unicodeScalars.map(\.value)
                if let n = at[exact] { members[n].value = v } else { at[exact] = members.count; members.append(KotlinMember(k, v)) }
                if take(",") { continue }
                return take("}") ? .object(members) : nil
            }
        case "[":
            i += 1
            var items: [KotlinElement] = []
            if take("]") { return .array(items) }
            while true {
                guard let v = value(depth: depth + 1) else { return nil }
                items.append(v)
                if take(",") { continue }
                return take("]") ? .array(items) : nil
            }
        default:
            let start = i
            while i < s.count, Self.isWord(s[i]) { i += 1 }
            guard i > start else { return nil }
            var word = String.UnicodeScalarView()
            word.append(contentsOf: s[start..<i])
            let w = String(word)
            return w == "null" ? .null : .bare(w)
        }
    }

    mutating func hex4() -> UInt32? {
        guard i + 4 <= s.count else { return nil }
        var v: UInt32 = 0
        for c in s[i..<(i + 4)] {
            guard let d = Character(c).hexDigitValue, c.isASCII else { return nil }
            v = v * 16 + UInt32(d)
        }
        i += 4
        return v
    }

    mutating func string() -> String? {
        guard i < s.count, s[i] == "\"" else { return nil }
        i += 1
        var out = String.UnicodeScalarView()
        while i < s.count {
            let c = s[i]; i += 1
            if c == "\"" { return String(out) }
            guard c == "\\" else { out.append(c); continue }
            guard i < s.count else { return nil }
            let e = s[i]; i += 1
            switch e {
            case "\"", "\\", "/": out.append(e)
            case "b": out.append("\u{08}")
            case "f": out.append("\u{0C}")
            case "n": out.append("\n")
            case "r": out.append("\r")
            case "t": out.append("\t")
            case "u":
                guard var cp = hex4() else { return nil }
                if (0xD800...0xDBFF).contains(cp), i + 6 <= s.count, s[i] == "\\", s[i + 1] == "u" {
                    i += 2
                    guard let low = hex4(), (0xDC00...0xDFFF).contains(low) else { return nil }
                    cp = 0x10000 + ((cp - 0xD800) << 10) + (low - 0xDC00)
                }
                // Half a surrogate pair: the JVM can hold one, a Swift string cannot.
                guard let u = Unicode.Scalar(cp) else { return nil }
                out.append(u)
            default: return nil
            }
        }
        return nil
    }
}

/// How the two number readers behind a typed rule field take a literal.
enum JavaNumber {
    /// `String.toDouble()` on the JVM: spaces and control characters trimmed, `1.`, `.5`, a `d` or
    /// `f` on the end, hexadecimal with a `p` exponent, `NaN`, `Infinity`.
    static func double(_ text: String) -> Double? {
        var c = Array(text.unicodeScalars)
        while let f = c.first, f.value <= 0x20 { c.removeFirst() }
        while let l = c.last, l.value <= 0x20 { c.removeLast() }
        var i = 0
        var negative = false
        if i < c.count, c[i] == "+" || c[i] == "-" { negative = c[i] == "-"; i += 1 }
        func rest(_ from: Int) -> String { var v = String.UnicodeScalarView(); v.append(contentsOf: c[from...]); return String(v) }
        if rest(i) == "NaN" { return .nan }
        if rest(i) == "Infinity" { return negative ? -.infinity : .infinity }
        let start = i
        var hex = false
        if i + 1 < c.count, c[i] == "0", c[i + 1] == "x" || c[i + 1] == "X" { hex = true; i += 2 }
        func digits() -> Int {
            let from = i
            while i < c.count, c[i].isASCII, let v = Character(c[i]).hexDigitValue, hex || v < 10 { i += 1 }
            return i - from
        }
        var mantissa = digits()
        if i < c.count, c[i] == "." { i += 1; mantissa += digits() }
        guard mantissa > 0 else { return nil }
        var exponent = false
        if i < c.count, hex ? (c[i] == "p" || c[i] == "P") : (c[i] == "e" || c[i] == "E") {
            i += 1
            if i < c.count, c[i] == "+" || c[i] == "-" { i += 1 }
            let from = i
            while i < c.count, ("0"..."9").contains(c[i]) { i += 1 }
            guard i > from else { return nil }
            exponent = true
        }
        if hex && !exponent { return nil }
        var end = i
        if end < c.count, "fFdD".unicodeScalars.contains(c[end]) { end += 1 }
        guard end == c.count else { return nil }
        var body = String.UnicodeScalarView()
        body.append(contentsOf: c[start..<i])
        guard let v = Double(String(body)) else { return nil }
        return negative ? -v : v
    }

    /// A `Double` field. NaN and Infinity read on the JVM and then throw on the next save, so here
    /// they count as unreadable and the clause is kept as it was.
    static func finite(_ text: String) -> Double? {
        double(text).flatMap { $0.isFinite ? $0 : nil }
    }

    /// kotlinx's `consumeNumericLiteral`, which a `Long` or `Int` field is read with. It takes an
    /// exponent (`1e3`) and refuses a `+` or a decimal point.
    static func long(_ text: String) -> Int64? {
        let c = Array(text.unicodeScalars)
        var i = 0
        func space() { while i < c.count, c[i] == " " || c[i] == "\t" || c[i] == "\n" || c[i] == "\r" { i += 1 } }
        space()
        var quoted = false
        if i < c.count, c[i] == "\"" { quoted = true; i += 1 }
        let start = i
        var total: Int64 = 0, exponent: Int64 = 0
        var negative = false, hasExponent = false, exponentUp = true
        while i < c.count {
            let ch = c[i]
            if (ch == "e" || ch == "E") && !hasExponent {
                if i == start { return nil }
                hasExponent = true; exponentUp = true; i += 1; continue
            }
            if (ch == "-" || ch == "+") && hasExponent { exponentUp = ch == "+"; i += 1; continue }
            if ch == "-" { if i != start { return nil }; negative = true; i += 1; continue }
            // Punctuation and space end the number; any other character has to be a digit.
            if ch == " " || ch == "\t" || ch == "\n" || ch == "\r" || ch == "{" || ch == "}" || ch == "[" || ch == "]"
                || ch == ":" || ch == "," || ch == "\"" || ch == "\\" { break }
            guard ("0"..."9").contains(ch) else { return nil }
            let digit = Int64(ch.value - 48)
            i += 1
            if hasExponent {
                exponent = exponent &* 10 &+ digit
                continue
            }
            // Wrapping, and only a positive result refused, as kotlinx does it: 2^64 reads as 0.
            total = total &* 10 &- digit
            if total > 0 { return nil }
        }
        if i == start || (negative && i == start + 1) { return nil }
        if quoted { if i >= c.count || c[i] != "\"" { return nil }; i += 1 }
        space()
        guard i == c.count else { return nil }
        if hasExponent {
            let d = Double(total) * pow(10.0, exponentUp ? Double(exponent) : -Double(exponent))
            // `floor(NaN) != NaN`, so a zero times an infinite power is refused too.
            if d.isNaN || d > Double(Int64.max) || d < Double(Int64.min) || d.rounded(.down) != d { return nil }
            total = d >= Double(Int64.max) ? Int64.max : Int64(d)
        }
        if negative { return total }
        return total == Int64.min ? nil : -total
    }
}
