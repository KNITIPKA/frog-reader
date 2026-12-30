//! Compact, table-driven, panic-free semantic syntax highlighter for Markdown code blocks.
//!
//! Emits non-overlapping UTF-8 byte spans tagged with FrogReader's 10 semantic roles
//! (`kw`, `str`, `num`, `cmt`, `type`, `fn`, `op`, `attr`, `add`, `del`) matching
//! `ReaderColors.markdownSyntaxColor(token)` on Kotlin, plus an HTML emitter
//! (`<span data-frog-syntax="...">...</span>`) with full HTML escaping.
//!
//! Guarantees exact preservation of indentation, newlines, Unicode, and arbitrarily
//! long lines with zero content loss; unknown languages degrade cleanly to plain text.

use crate::markdown::sanitize::escape_html_text;

/// One highlighted UTF-8 byte span `[start, end)` within the input source string.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) struct HighlightSpan {
    pub start: usize,
    pub end: usize,
    pub role: &'static str,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum LangKind {
    Kotlin,
    Python,
    JsTs,
    Json,
    Yaml,
    HtmlXml,
    Diff,
    Bash,
    Sql,
    Rust,
    Java,
    CCpp,
    Css,
    Markdown,
}

fn classify_language(lang: &str) -> Option<LangKind> {
    let trimmed = lang.trim();
    if trimmed.is_empty() {
        return None;
    }
    match trimmed.to_ascii_lowercase().as_str() {
        "kotlin" | "kt" | "kts" => Some(LangKind::Kotlin),
        "python" | "py" => Some(LangKind::Python),
        "javascript" | "js" | "typescript" | "ts" | "jsx" | "tsx" | "mjs" | "cjs" => {
            Some(LangKind::JsTs)
        }
        "json" | "jsonc" => Some(LangKind::Json),
        "yaml" | "yml" => Some(LangKind::Yaml),
        "html" | "xml" | "svg" | "xhtml" => Some(LangKind::HtmlXml),
        "diff" | "patch" => Some(LangKind::Diff),
        "bash" | "sh" | "shell" | "zsh" => Some(LangKind::Bash),
        "sql" => Some(LangKind::Sql),
        "rust" | "rs" => Some(LangKind::Rust),
        "java" => Some(LangKind::Java),
        "c" | "cpp" | "c++" | "h" | "hpp" | "cc" | "cxx" => Some(LangKind::CCpp),
        "css" | "scss" => Some(LangKind::Css),
        "markdown" | "md" => Some(LangKind::Markdown),
        _ => None,
    }
}

/// Tokenizes `code` according to `lang`, returning sorted, non-overlapping semantic spans.
/// Unknown or plain-text languages return an empty `Vec`.
pub(crate) fn tokenize(lang: &str, code: &str) -> Vec<HighlightSpan> {
    if code.is_empty() {
        return Vec::new();
    }
    let Some(kind) = classify_language(lang) else {
        return Vec::new();
    };
    let mut spans = Vec::new();
    match kind {
        LangKind::Diff => lex_diff(code, &mut spans),
        LangKind::Json => lex_json(code, &mut spans),
        LangKind::Yaml => lex_yaml(code, &mut spans),
        LangKind::HtmlXml => lex_html(code, &mut spans),
        LangKind::Css => lex_css(code, &mut spans),
        LangKind::Markdown => lex_markdown(code, &mut spans),
        LangKind::Bash => lex_bash(code, &mut spans),
        _ => lex_imperative(code, imperative_spec(kind), &mut spans),
    }
    spans
}

/// Highlights `code` into HTML with `<span data-frog-syntax="...">...</span>` (HTML-escaped).
/// Unknown languages emit plain HTML-escaped text with zero content loss.
#[allow(dead_code)]
pub(crate) fn highlight_html(lang: &str, code: &str, out: &mut String) {
    let spans = tokenize(lang, code);
    if spans.is_empty() {
        escape_html_text(out, code);
        return;
    }
    let mut cursor = 0usize;
    for span in spans {
        if span.start < cursor || span.end <= span.start || span.end > code.len() {
            continue;
        }
        if span.start > cursor {
            escape_html_text(out, &code[cursor..span.start]);
        }
        out.push_str("<span data-frog-syntax=\"");
        out.push_str(span.role);
        out.push_str("\">");
        escape_html_text(out, &code[span.start..span.end]);
        out.push_str("</span>");
        cursor = span.end;
    }
    if cursor < code.len() {
        escape_html_text(out, &code[cursor..]);
    }
}

// --------------------------------------------------------------------------- UTF-8 & Char Helpers

#[inline]
fn next_char_len(s: &str, idx: usize) -> usize {
    let b = s.as_bytes()[idx];
    if b < 0x80 {
        1
    } else {
        s[idx..].chars().next().map_or(1, char::len_utf8)
    }
}

#[inline]
fn is_ident_start(b: u8) -> bool {
    b.is_ascii_alphabetic() || b == b'_'
}

#[inline]
fn is_ident_continue(b: u8) -> bool {
    b.is_ascii_alphanumeric() || b == b'_'
}

#[inline]
fn push_span(out: &mut Vec<HighlightSpan>, start: usize, end: usize, role: &'static str) {
    if start < end {
        out.push(HighlightSpan { start, end, role });
    }
}

fn scan_line_end(bytes: &[u8], mut i: usize) -> usize {
    while i < bytes.len() && bytes[i] != b'\n' {
        i += 1;
    }
    i
}

fn scan_quoted(code: &str, start: usize, quote: u8, allow_escape: bool) -> usize {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = start + 1;
    while i < len {
        let b = bytes[i];
        if allow_escape && b == b'\\' && i + 1 < len {
            i += 1;
            i += next_char_len(code, i);
            continue;
        }
        if b == quote {
            return i + 1;
        }
        if b == b'\n' && quote != b'`' {
            return i;
        }
        i += next_char_len(code, i);
    }
    len
}

fn scan_triple_quoted(code: &str, start: usize, quote: u8) -> usize {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = start + 3;
    while i < len {
        let b = bytes[i];
        if b == b'\\' && i + 1 < len {
            i += 1;
            i += next_char_len(code, i);
            continue;
        }
        if b == quote && i + 2 < len && bytes[i + 1] == quote && bytes[i + 2] == quote {
            return i + 3;
        }
        i += next_char_len(code, i);
    }
    len
}

fn scan_block_comment(code: &str, start: usize) -> usize {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = start + 2;
    while i + 1 < len {
        if bytes[i] == b'*' && bytes[i + 1] == b'/' {
            return i + 2;
        }
        i += next_char_len(code, i);
    }
    len
}

fn scan_number(bytes: &[u8], start: usize) -> usize {
    let len = bytes.len();
    let mut i = start;
    if i + 1 < len
        && bytes[i] == b'0'
        && matches!(bytes[i + 1], b'x' | b'X' | b'b' | b'B' | b'o' | b'O')
    {
        i += 2;
        while i < len && (bytes[i].is_ascii_hexdigit() || bytes[i] == b'_') {
            i += 1;
        }
    } else {
        while i < len && (bytes[i].is_ascii_digit() || bytes[i] == b'_') {
            i += 1;
        }
        if i + 1 < len && bytes[i] == b'.' && bytes[i + 1].is_ascii_digit() {
            i += 1;
            while i < len && (bytes[i].is_ascii_digit() || bytes[i] == b'_') {
                i += 1;
            }
        }
        if i < len && matches!(bytes[i], b'e' | b'E') {
            let mut j = i + 1;
            if j < len && matches!(bytes[j], b'+' | b'-') {
                j += 1;
            }
            if j < len && bytes[j].is_ascii_digit() {
                i = j + 1;
                while i < len && (bytes[i].is_ascii_digit() || bytes[i] == b'_') {
                    i += 1;
                }
            }
        }
    }
    while i < len && (bytes[i].is_ascii_alphabetic() || bytes[i] == b'_') {
        i += 1;
    }
    i
}

// --------------------------------------------------------------------------- Table-Driven Imperative Lexer

#[derive(Clone, Copy)]
struct LangSpec {
    keywords: &'static [&'static str],
    types: &'static [&'static str],
    case_insensitive: bool,
    slash_comments: bool,
    hash_comments: bool,
    dash_comments: bool,
    triple_double_str: bool,
    triple_single_str: bool,
    backtick_str: bool,
    at_attr: bool,
    rust_mode: bool,
    c_preproc: bool,
    sql_double_single_escape: bool,
}

const KOTLIN_KW: &[&str] = &[
    "abstract",
    "actual",
    "annotation",
    "as",
    "break",
    "by",
    "catch",
    "class",
    "companion",
    "const",
    "constructor",
    "continue",
    "crossinline",
    "data",
    "do",
    "else",
    "enum",
    "expect",
    "external",
    "false",
    "final",
    "finally",
    "for",
    "fun",
    "get",
    "if",
    "import",
    "in",
    "infix",
    "init",
    "inline",
    "inner",
    "interface",
    "internal",
    "is",
    "it",
    "lateinit",
    "noinline",
    "null",
    "object",
    "open",
    "operator",
    "out",
    "override",
    "package",
    "private",
    "protected",
    "public",
    "reified",
    "return",
    "sealed",
    "set",
    "super",
    "suspend",
    "tailrec",
    "this",
    "throw",
    "true",
    "try",
    "typealias",
    "typeof",
    "val",
    "value",
    "var",
    "vararg",
    "when",
    "where",
    "while",
];

const PYTHON_KW: &[&str] = &[
    "False", "None", "True", "and", "as", "assert", "async", "await", "break", "case", "class",
    "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global", "if",
    "import", "in", "is", "lambda", "match", "nonlocal", "not", "or", "pass", "raise", "return",
    "try", "while", "with", "yield",
];
const PYTHON_TYPES: &[&str] = &[
    "bool",
    "bytes",
    "dict",
    "float",
    "frozenset",
    "int",
    "list",
    "object",
    "set",
    "str",
    "tuple",
    "type",
];

const JS_KW: &[&str] = &[
    "abstract",
    "as",
    "async",
    "await",
    "break",
    "case",
    "catch",
    "class",
    "const",
    "continue",
    "debugger",
    "declare",
    "default",
    "delete",
    "do",
    "else",
    "enum",
    "export",
    "extends",
    "false",
    "finally",
    "for",
    "from",
    "function",
    "if",
    "implements",
    "import",
    "in",
    "instanceof",
    "interface",
    "keyof",
    "let",
    "namespace",
    "new",
    "null",
    "of",
    "package",
    "private",
    "protected",
    "public",
    "readonly",
    "return",
    "static",
    "super",
    "switch",
    "this",
    "throw",
    "true",
    "try",
    "type",
    "typeof",
    "undefined",
    "var",
    "void",
    "while",
    "with",
    "yield",
];
const JS_TYPES: &[&str] = &[
    "any", "bigint", "boolean", "never", "number", "object", "string", "symbol", "unknown",
];

const RUST_KW: &[&str] = &[
    "Self", "as", "async", "await", "break", "const", "continue", "crate", "dyn", "else", "enum",
    "extern", "false", "fn", "for", "if", "impl", "in", "let", "loop", "match", "mod", "move",
    "mut", "pub", "ref", "return", "self", "static", "struct", "super", "trait", "true", "type",
    "unsafe", "use", "where", "while",
];
const RUST_TYPES: &[&str] = &[
    "bool", "char", "f32", "f64", "i128", "i16", "i32", "i64", "i8", "isize", "str", "u128", "u16",
    "u32", "u64", "u8", "usize",
];

const JAVA_KW: &[&str] = &[
    "abstract",
    "assert",
    "break",
    "case",
    "catch",
    "class",
    "const",
    "continue",
    "default",
    "do",
    "else",
    "enum",
    "extends",
    "false",
    "final",
    "finally",
    "for",
    "goto",
    "if",
    "implements",
    "import",
    "instanceof",
    "interface",
    "native",
    "new",
    "null",
    "package",
    "private",
    "protected",
    "public",
    "record",
    "return",
    "sealed",
    "static",
    "strictfp",
    "super",
    "switch",
    "synchronized",
    "this",
    "throw",
    "throws",
    "transient",
    "true",
    "try",
    "var",
    "volatile",
    "while",
    "yield",
];
const JAVA_TYPES: &[&str] = &[
    "boolean", "byte", "char", "double", "float", "int", "long", "short", "void",
];

const C_KW: &[&str] = &[
    "alignas",
    "alignof",
    "auto",
    "break",
    "case",
    "catch",
    "class",
    "const",
    "constexpr",
    "continue",
    "default",
    "delete",
    "do",
    "else",
    "enum",
    "explicit",
    "extern",
    "false",
    "for",
    "friend",
    "goto",
    "if",
    "inline",
    "mutable",
    "namespace",
    "new",
    "noexcept",
    "nullptr",
    "operator",
    "override",
    "private",
    "protected",
    "public",
    "register",
    "return",
    "sizeof",
    "static",
    "struct",
    "switch",
    "template",
    "this",
    "throw",
    "true",
    "try",
    "typedef",
    "typename",
    "union",
    "using",
    "virtual",
    "volatile",
    "while",
];
const C_TYPES: &[&str] = &[
    "bool", "char", "double", "float", "int", "int16_t", "int32_t", "int64_t", "int8_t", "long",
    "short", "signed", "size_t", "uint16_t", "uint32_t", "uint64_t", "uint8_t", "unsigned", "void",
];

const SQL_KW: &[&str] = &[
    "all",
    "alter",
    "and",
    "as",
    "asc",
    "begin",
    "between",
    "by",
    "case",
    "check",
    "commit",
    "constraint",
    "create",
    "cross",
    "database",
    "default",
    "delete",
    "desc",
    "distinct",
    "drop",
    "else",
    "end",
    "exists",
    "explain",
    "false",
    "foreign",
    "from",
    "full",
    "group",
    "having",
    "ilike",
    "in",
    "index",
    "inner",
    "insert",
    "into",
    "is",
    "join",
    "key",
    "left",
    "like",
    "limit",
    "not",
    "null",
    "offset",
    "on",
    "or",
    "order",
    "outer",
    "primary",
    "recursive",
    "references",
    "returning",
    "right",
    "rollback",
    "select",
    "set",
    "table",
    "then",
    "true",
    "union",
    "unique",
    "update",
    "values",
    "view",
    "when",
    "where",
    "with",
];
const SQL_TYPES: &[&str] = &[
    "bigint",
    "blob",
    "bool",
    "boolean",
    "char",
    "date",
    "decimal",
    "double",
    "float",
    "int",
    "integer",
    "json",
    "jsonb",
    "numeric",
    "real",
    "smallint",
    "text",
    "time",
    "timestamp",
    "uuid",
    "varchar",
];

fn imperative_spec(kind: LangKind) -> LangSpec {
    match kind {
        LangKind::Kotlin => LangSpec {
            keywords: KOTLIN_KW,
            types: &[],
            case_insensitive: false,
            slash_comments: true,
            hash_comments: false,
            dash_comments: false,
            triple_double_str: true,
            triple_single_str: false,
            backtick_str: false,
            at_attr: true,
            rust_mode: false,
            c_preproc: false,
            sql_double_single_escape: false,
        },
        LangKind::Python => LangSpec {
            keywords: PYTHON_KW,
            types: PYTHON_TYPES,
            case_insensitive: false,
            slash_comments: false,
            hash_comments: true,
            dash_comments: false,
            triple_double_str: true,
            triple_single_str: true,
            backtick_str: false,
            at_attr: true,
            rust_mode: false,
            c_preproc: false,
            sql_double_single_escape: false,
        },
        LangKind::JsTs => LangSpec {
            keywords: JS_KW,
            types: JS_TYPES,
            case_insensitive: false,
            slash_comments: true,
            hash_comments: false,
            dash_comments: false,
            triple_double_str: false,
            triple_single_str: false,
            backtick_str: true,
            at_attr: true,
            rust_mode: false,
            c_preproc: false,
            sql_double_single_escape: false,
        },
        LangKind::Rust => LangSpec {
            keywords: RUST_KW,
            types: RUST_TYPES,
            case_insensitive: false,
            slash_comments: true,
            hash_comments: false,
            dash_comments: false,
            triple_double_str: false,
            triple_single_str: false,
            backtick_str: false,
            at_attr: false,
            rust_mode: true,
            c_preproc: false,
            sql_double_single_escape: false,
        },
        LangKind::Java => LangSpec {
            keywords: JAVA_KW,
            types: JAVA_TYPES,
            case_insensitive: false,
            slash_comments: true,
            hash_comments: false,
            dash_comments: false,
            triple_double_str: true,
            triple_single_str: false,
            backtick_str: false,
            at_attr: true,
            rust_mode: false,
            c_preproc: false,
            sql_double_single_escape: false,
        },
        LangKind::CCpp => LangSpec {
            keywords: C_KW,
            types: C_TYPES,
            case_insensitive: false,
            slash_comments: true,
            hash_comments: false,
            dash_comments: false,
            triple_double_str: false,
            triple_single_str: false,
            backtick_str: false,
            at_attr: false,
            rust_mode: false,
            c_preproc: true,
            sql_double_single_escape: false,
        },
        LangKind::Sql => LangSpec {
            keywords: SQL_KW,
            types: SQL_TYPES,
            case_insensitive: true,
            slash_comments: false,
            hash_comments: false,
            dash_comments: true,
            triple_double_str: false,
            triple_single_str: false,
            backtick_str: false,
            at_attr: false,
            rust_mode: false,
            c_preproc: false,
            sql_double_single_escape: true,
        },
        _ => unreachable!(),
    }
}

fn contains_word(list: &[&str], word: &str, case_insensitive: bool) -> bool {
    if case_insensitive {
        let lower = word.to_ascii_lowercase();
        list.binary_search(&lower.as_str()).is_ok()
    } else {
        list.binary_search(&word).is_ok()
    }
}

fn lex_imperative(code: &str, spec: LangSpec, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    let mut line_start = true;

    while i < len {
        let b = bytes[i];
        if b == b'\n' {
            line_start = true;
            i += 1;
            continue;
        }
        if b == b' ' || b == b'\t' || b == b'\r' {
            i += 1;
            continue;
        }

        // Line & block comments
        if spec.slash_comments && b == b'/' && i + 1 < len {
            if bytes[i + 1] == b'/' {
                let end = scan_line_end(bytes, i + 2);
                push_span(out, i, end, "cmt");
                i = end;
                line_start = false;
                continue;
            }
            if bytes[i + 1] == b'*' {
                let end = scan_block_comment(code, i);
                push_span(out, i, end, "cmt");
                i = end;
                line_start = false;
                continue;
            }
        }
        if spec.hash_comments && b == b'#' {
            let end = scan_line_end(bytes, i + 1);
            push_span(out, i, end, "cmt");
            i = end;
            line_start = false;
            continue;
        }
        if spec.dash_comments {
            if b == b'-' && i + 1 < len && bytes[i + 1] == b'-' {
                let end = scan_line_end(bytes, i + 2);
                push_span(out, i, end, "cmt");
                i = end;
                line_start = false;
                continue;
            }
            if b == b'/' && i + 1 < len && bytes[i + 1] == b'*' {
                let end = scan_block_comment(code, i);
                push_span(out, i, end, "cmt");
                i = end;
                line_start = false;
                continue;
            }
        }

        // C/C++ preprocessor directives at start of line
        if spec.c_preproc && line_start && b == b'#' {
            let mut j = i + 1;
            while j < len && matches!(bytes[j], b' ' | b'\t') {
                j += 1;
            }
            while j < len && is_ident_continue(bytes[j]) {
                j += 1;
            }
            push_span(out, i, j, "attr");
            i = j;
            line_start = false;
            continue;
        }

        // Rust attributes `#[...]` / `#![...]`
        if spec.rust_mode && b == b'#' {
            let bracket_pos = if i + 1 < len && bytes[i + 1] == b'[' {
                Some(i + 1)
            } else if i + 2 < len && bytes[i + 1] == b'!' && bytes[i + 2] == b'[' {
                Some(i + 2)
            } else {
                None
            };
            if let Some(bp) = bracket_pos {
                let mut depth = 0usize;
                let mut j = bp;
                while j < len {
                    match bytes[j] {
                        b'[' => depth += 1,
                        b']' => {
                            depth = depth.saturating_sub(1);
                            if depth == 0 {
                                j += 1;
                                break;
                            }
                        }
                        b'\n' => break,
                        _ => {}
                    }
                    j += next_char_len(code, j);
                }
                push_span(out, i, j, "attr");
                i = j;
                line_start = false;
                continue;
            }
        }

        // `@Annotation` / `@decorator`
        if spec.at_attr && b == b'@' && i + 1 < len && is_ident_start(bytes[i + 1]) {
            let mut j = i + 2;
            while j < len && (is_ident_continue(bytes[j]) || bytes[j] == b'.') {
                j += 1;
            }
            push_span(out, i, j, "attr");
            i = j;
            line_start = false;
            continue;
        }

        line_start = false;

        // Strings
        if b == b'"' {
            let end = if spec.triple_double_str
                && i + 2 < len
                && bytes[i + 1] == b'"'
                && bytes[i + 2] == b'"'
            {
                scan_triple_quoted(code, i, b'"')
            } else {
                scan_quoted(code, i, b'"', true)
            };
            push_span(out, i, end, "str");
            i = end;
            continue;
        }
        if b == b'\'' {
            if spec.rust_mode {
                // Distinguish Rust char literal (`'a'`, `'\n'`) from lifetime (`'a`, `'static`).
                if let Some(end) = scan_rust_char_literal(code, i) {
                    push_span(out, i, end, "str");
                    i = end;
                    continue;
                }
                if i + 1 < len && is_ident_start(bytes[i + 1]) {
                    let mut j = i + 2;
                    while j < len && is_ident_continue(bytes[j]) {
                        j += 1;
                    }
                    push_span(out, i, j, "attr");
                    i = j;
                    continue;
                }
                i += 1;
                continue;
            }
            let end = if spec.triple_single_str
                && i + 2 < len
                && bytes[i + 1] == b'\''
                && bytes[i + 2] == b'\''
            {
                scan_triple_quoted(code, i, b'\'')
            } else if spec.sql_double_single_escape {
                scan_sql_single_quoted(code, i)
            } else {
                scan_quoted(code, i, b'\'', true)
            };
            push_span(out, i, end, "str");
            i = end;
            continue;
        }
        if spec.backtick_str && b == b'`' {
            let end = scan_quoted(code, i, b'`', true);
            push_span(out, i, end, "str");
            i = end;
            continue;
        }

        // Numbers
        if b.is_ascii_digit() {
            let end = scan_number(bytes, i);
            push_span(out, i, end, "num");
            i = end;
            continue;
        }

        // Identifiers, keywords, types, functions
        if is_ident_start(b) {
            let mut j = i + 1;
            while j < len && is_ident_continue(bytes[j]) {
                j += 1;
            }
            // Python string prefixes (`f"..."`, `r'...'`, `b"..."`)
            if spec.hash_comments
                && j - i <= 2
                && j < len
                && matches!(bytes[j], b'"' | b'\'')
                && bytes[i..j]
                    .iter()
                    .all(|&c| matches!(c, b'r' | b'R' | b'f' | b'F' | b'b' | b'B' | b'u' | b'U'))
            {
                let q = bytes[j];
                let end = if ((q == b'"' && spec.triple_double_str)
                    || (q == b'\'' && spec.triple_single_str))
                    && j + 2 < len
                    && bytes[j + 1] == q
                    && bytes[j + 2] == q
                {
                    scan_triple_quoted(code, j, q)
                } else {
                    scan_quoted(code, j, q, true)
                };
                push_span(out, i, end, "str");
                i = end;
                continue;
            }
            let word = &code[i..j];
            if contains_word(spec.keywords, word, spec.case_insensitive) {
                push_span(out, i, j, "kw");
            } else if contains_word(spec.types, word, spec.case_insensitive) {
                push_span(out, i, j, "type");
            } else if spec.rust_mode && j < len && bytes[j] == b'!' {
                push_span(out, i, j + 1, "fn");
                i = j + 1;
                continue;
            } else {
                let mut k = j;
                while k < len && matches!(bytes[k], b' ' | b'\t') {
                    k += 1;
                }
                if k < len && bytes[k] == b'(' {
                    push_span(out, i, j, "fn");
                } else if !spec.case_insensitive
                    && word.as_bytes()[0].is_ascii_uppercase()
                    && word.as_bytes().iter().any(|c| c.is_ascii_lowercase())
                {
                    push_span(out, i, j, "type");
                }
            }
            i = j;
            continue;
        }

        // Operators
        if matches!(
            b,
            b'+' | b'-'
                | b'*'
                | b'/'
                | b'%'
                | b'='
                | b'<'
                | b'>'
                | b'!'
                | b'&'
                | b'|'
                | b'^'
                | b'~'
                | b'?'
                | b':'
        ) {
            let mut j = i + 1;
            if j < len
                && matches!(
                    (b, bytes[j]),
                    (b'=', b'=')
                        | (b'!', b'=')
                        | (b'<', b'=')
                        | (b'>', b'=')
                        | (b'&', b'&')
                        | (b'|', b'|')
                        | (b'-', b'>')
                        | (b'=', b'>')
                        | (b':', b':')
                        | (b'?', b':')
                        | (b'?', b'.')
                        | (b'+', b'=')
                        | (b'-', b'=')
                        | (b'*', b'=')
                        | (b'/', b'=')
                        | (b'<', b'<')
                        | (b'>', b'>')
                )
            {
                j += 1;
            }
            push_span(out, i, j, "op");
            i = j;
            continue;
        }

        i += next_char_len(code, i);
    }
}

fn scan_rust_char_literal(code: &str, start: usize) -> Option<usize> {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = start + 1;
    if i >= len || bytes[i] == b'\n' || bytes[i] == b'\'' {
        return None;
    }
    if bytes[i] == b'\\' {
        i += 1;
        if i >= len {
            return None;
        }
        i += next_char_len(code, i);
        // Handle `\xNN` or `\u{...}` escapes cleanly.
        while i < len && bytes[i] != b'\'' && bytes[i] != b'\n' && i - start <= 12 {
            i += next_char_len(code, i);
        }
    } else {
        i += next_char_len(code, i);
    }
    (i < len && bytes[i] == b'\'').then_some(i + 1)
}

fn scan_sql_single_quoted(code: &str, start: usize) -> usize {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = start + 1;
    while i < len {
        if bytes[i] == b'\'' {
            if i + 1 < len && bytes[i + 1] == b'\'' {
                i += 2;
                continue;
            }
            return i + 1;
        }
        i += next_char_len(code, i);
    }
    len
}

// --------------------------------------------------------------------------- Specialized Lexers

fn lex_diff(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    while i < len {
        let line_end = scan_line_end(bytes, i);
        if line_end > i {
            let line = &code[i..line_end];
            if line.starts_with("@@")
                || line.starts_with("diff ")
                || line.starts_with("index ")
                || line.starts_with("+++ ")
                || line.starts_with("--- ")
            {
                push_span(out, i, line_end, "attr");
            } else if line.starts_with('+') {
                push_span(out, i, line_end, "add");
            } else if line.starts_with('-') {
                push_span(out, i, line_end, "del");
            }
        }
        i = if line_end < len { line_end + 1 } else { len };
    }
}

fn lex_json(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    while i < len {
        let b = bytes[i];
        if b == b'"' {
            let end = scan_quoted(code, i, b'"', true);
            let mut k = end;
            while k < len && matches!(bytes[k], b' ' | b'\t' | b'\r' | b'\n') {
                k += 1;
            }
            let role = if k < len && bytes[k] == b':' {
                "attr"
            } else {
                "str"
            };
            push_span(out, i, end, role);
            i = end;
            continue;
        }
        if b == b'-' && i + 1 < len && bytes[i + 1].is_ascii_digit() {
            let end = scan_number(bytes, i + 1);
            push_span(out, i, end, "num");
            i = end;
            continue;
        }
        if b.is_ascii_digit() {
            let end = scan_number(bytes, i);
            push_span(out, i, end, "num");
            i = end;
            continue;
        }
        if is_ident_start(b) {
            let mut j = i + 1;
            while j < len && is_ident_continue(bytes[j]) {
                j += 1;
            }
            let word = &code[i..j];
            if matches!(word, "true" | "false" | "null") {
                push_span(out, i, j, "kw");
            }
            i = j;
            continue;
        }
        i += next_char_len(code, i);
    }
}

fn lex_yaml(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    while i < len {
        let line_end = scan_line_end(bytes, i);
        let mut p = i;
        while p < line_end && matches!(bytes[p], b' ' | b'\t') {
            p += 1;
        }
        if p < line_end {
            let rest = &code[p..line_end];
            if bytes[p] == b'#' {
                push_span(out, p, line_end, "cmt");
            } else if rest == "---" || rest == "..." {
                push_span(out, p, line_end, "op");
            } else {
                if bytes[p] == b'-' && (p + 1 == line_end || matches!(bytes[p + 1], b' ' | b'\t')) {
                    push_span(out, p, p + 1, "op");
                    p += 1;
                    while p < line_end && matches!(bytes[p], b' ' | b'\t') {
                        p += 1;
                    }
                }
                if let Some(colon_rel) = find_yaml_key_colon(&code[p..line_end]) {
                    let key_end = p + colon_rel;
                    push_span(out, p, key_end, "attr");
                    push_span(out, key_end, key_end + 1, "op");
                    lex_yaml_value(code, key_end + 1, line_end, out);
                } else {
                    lex_yaml_value(code, p, line_end, out);
                }
            }
        }
        i = if line_end < len { line_end + 1 } else { len };
    }
}

fn find_yaml_key_colon(slice: &str) -> Option<usize> {
    let bytes = slice.as_bytes();
    if bytes.is_empty() || matches!(bytes[0], b'#' | b'"' | b'\'' | b'[' | b'{') {
        return None;
    }
    for (idx, &b) in bytes.iter().enumerate() {
        if b == b':' && (idx + 1 == bytes.len() || matches!(bytes[idx + 1], b' ' | b'\t')) {
            return (idx > 0).then_some(idx);
        }
    }
    None
}

fn lex_yaml_value(code: &str, start: usize, line_end: usize, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let mut i = start;
    while i < line_end && matches!(bytes[i], b' ' | b'\t') {
        i += 1;
    }
    if i >= line_end {
        return;
    }
    // Find inline comment (` #...`) outside quotes.
    let mut val_end = line_end;
    let mut q: Option<u8> = None;
    let mut k = i;
    while k < line_end {
        let b = bytes[k];
        if let Some(quote) = q {
            if b == b'\\' && quote == b'"' && k + 1 < line_end {
                k += 1;
                k += next_char_len(code, k);
                continue;
            }
            if b == quote {
                q = None;
            }
        } else if matches!(b, b'"' | b'\'') {
            q = Some(b);
        } else if b == b'#' && (k == i || matches!(bytes[k - 1], b' ' | b'\t')) {
            val_end = k;
            break;
        }
        k += next_char_len(code, k);
    }

    let mut trim_end = val_end;
    while trim_end > i && matches!(bytes[trim_end - 1], b' ' | b'\t') {
        trim_end -= 1;
    }
    if trim_end > i {
        let val = &code[i..trim_end];
        if (val.starts_with('"') && val.ends_with('"') && val.len() >= 2)
            || (val.starts_with('\'') && val.ends_with('\'') && val.len() >= 2)
        {
            push_span(out, i, trim_end, "str");
        } else if matches!(
            val.to_ascii_lowercase().as_str(),
            "true" | "false" | "null" | "~" | "yes" | "no"
        ) {
            push_span(out, i, trim_end, "kw");
        } else if is_plain_number(val) {
            push_span(out, i, trim_end, "num");
        }
    }
    if val_end < line_end {
        push_span(out, val_end, line_end, "cmt");
    }
}

fn is_plain_number(s: &str) -> bool {
    let body = s
        .strip_prefix('-')
        .or_else(|| s.strip_prefix('+'))
        .unwrap_or(s);
    if body.is_empty() {
        return false;
    }
    let mut has_digit = false;
    let mut dots = 0usize;
    for b in body.bytes() {
        if b.is_ascii_digit() {
            has_digit = true;
        } else if b == b'.' {
            dots += 1;
            if dots > 1 {
                return false;
            }
        } else {
            return false;
        }
    }
    has_digit
}

fn lex_html(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    while i < len {
        if bytes[i] != b'<' {
            i += next_char_len(code, i);
            continue;
        }
        if code[i..].starts_with("<!--") {
            let end = code[i + 4..].find("-->").map_or(len, |rel| i + 4 + rel + 3);
            push_span(out, i, end, "cmt");
            i = end;
            continue;
        }
        if i + 1 < len && matches!(bytes[i + 1], b'!' | b'?') {
            let end = code[i + 2..].find('>').map_or(len, |rel| i + 2 + rel + 1);
            push_span(out, i, end, "attr");
            i = end;
            continue;
        }
        let open_end = if i + 1 < len && bytes[i + 1] == b'/' {
            i + 2
        } else {
            i + 1
        };
        if open_end >= len || !bytes[open_end].is_ascii_alphabetic() {
            i += 1;
            continue;
        }
        push_span(out, i, open_end, "op");
        let name_start = open_end;
        let mut j = name_start + 1;
        while j < len
            && (bytes[j].is_ascii_alphanumeric() || matches!(bytes[j], b'-' | b':' | b'_'))
        {
            j += 1;
        }
        push_span(out, name_start, j, "type");

        // Attributes until `>`
        while j < len {
            let b = bytes[j];
            if b == b'>' {
                push_span(out, j, j + 1, "op");
                j += 1;
                break;
            }
            if b == b'/' && j + 1 < len && bytes[j + 1] == b'>' {
                push_span(out, j, j + 2, "op");
                j += 2;
                break;
            }
            if b == b'=' {
                push_span(out, j, j + 1, "op");
                j += 1;
                continue;
            }
            if b == b'"' || b == b'\'' {
                let end = scan_quoted(code, j, b, false);
                push_span(out, j, end, "str");
                j = end;
                continue;
            }
            if b.is_ascii_alphabetic() || matches!(b, b'_' | b':' | b'@') {
                let attr_start = j;
                j += 1;
                while j < len
                    && (bytes[j].is_ascii_alphanumeric()
                        || matches!(bytes[j], b'-' | b':' | b'_' | b'.'))
                {
                    j += 1;
                }
                push_span(out, attr_start, j, "attr");
                continue;
            }
            j += next_char_len(code, j);
        }
        i = j;
    }
}

fn lex_css(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    let mut brace_depth = 0usize;
    while i < len {
        let b = bytes[i];
        if b == b'/' && i + 1 < len {
            if bytes[i + 1] == b'*' {
                let end = scan_block_comment(code, i);
                push_span(out, i, end, "cmt");
                i = end;
                continue;
            }
            if bytes[i + 1] == b'/' {
                let end = scan_line_end(bytes, i + 2);
                push_span(out, i, end, "cmt");
                i = end;
                continue;
            }
        }
        if b == b'{' {
            brace_depth += 1;
            i += 1;
            continue;
        }
        if b == b'}' {
            brace_depth = brace_depth.saturating_sub(1);
            i += 1;
            continue;
        }
        if b == b'"' || b == b'\'' {
            let end = scan_quoted(code, i, b, true);
            push_span(out, i, end, "str");
            i = end;
            continue;
        }
        if b == b'@' && i + 1 < len && bytes[i + 1].is_ascii_alphabetic() {
            let mut j = i + 2;
            while j < len && (bytes[j].is_ascii_alphanumeric() || bytes[j] == b'-') {
                j += 1;
            }
            push_span(out, i, j, "kw");
            i = j;
            continue;
        }
        if b == b'#' && i + 1 < len && bytes[i + 1].is_ascii_hexdigit() && brace_depth > 0 {
            let mut j = i + 2;
            while j < len && bytes[j].is_ascii_hexdigit() {
                j += 1;
            }
            push_span(out, i, j, "num");
            i = j;
            continue;
        }
        if b.is_ascii_digit() {
            let mut end = scan_number(bytes, i);
            if end < len && bytes[end] == b'%' {
                end += 1;
            }
            push_span(out, i, end, "num");
            i = end;
            continue;
        }
        if (b == b'.' || b == b'#')
            && brace_depth == 0
            && i + 1 < len
            && is_ident_start(bytes[i + 1])
        {
            let mut j = i + 2;
            while j < len && (is_ident_continue(bytes[j]) || bytes[j] == b'-') {
                j += 1;
            }
            push_span(out, i, j, "type");
            i = j;
            continue;
        }
        if is_ident_start(b) || b == b'-' {
            let mut j = i + 1;
            while j < len && (is_ident_continue(bytes[j]) || bytes[j] == b'-') {
                j += 1;
            }
            if j > i + 1 || is_ident_start(b) {
                let mut k = j;
                while k < len && matches!(bytes[k], b' ' | b'\t') {
                    k += 1;
                }
                if brace_depth > 0 && k < len && bytes[k] == b':' {
                    push_span(out, i, j, "attr");
                } else if k < len && bytes[k] == b'(' {
                    push_span(out, i, j, "fn");
                } else if brace_depth == 0 && is_ident_start(b) {
                    push_span(out, i, j, "type");
                }
            }
            i = j;
            continue;
        }
        i += next_char_len(code, i);
    }
}

const BASH_KW: &[&str] = &[
    "break", "case", "continue", "declare", "do", "done", "elif", "else", "esac", "eval", "exec",
    "exit", "export", "fi", "for", "function", "if", "in", "local", "readonly", "return", "select",
    "shift", "source", "then", "time", "trap", "typeset", "unset", "until", "while",
];
const BASH_BUILTINS: &[&str] = &[
    "awk", "cargo", "cat", "cd", "chmod", "chown", "cp", "curl", "docker", "echo", "find", "git",
    "grep", "ls", "mkdir", "mv", "npm", "printf", "pwd", "python", "python3", "read", "rm", "sed",
    "test", "wget", "xargs",
];

fn lex_bash(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    let mut prev_ws = true;
    while i < len {
        let b = bytes[i];
        if b == b'#' && prev_ws {
            let end = scan_line_end(bytes, i + 1);
            push_span(out, i, end, "cmt");
            i = end;
            prev_ws = false;
            continue;
        }
        if matches!(b, b' ' | b'\t' | b'\r' | b'\n') {
            prev_ws = true;
            i += 1;
            continue;
        }
        prev_ws = false;
        if b == b'"' || b == b'\'' {
            let end = scan_quoted(code, i, b, b == b'"');
            push_span(out, i, end, "str");
            i = end;
            continue;
        }
        if b == b'$' && i + 1 < len {
            let mut j = i + 1;
            if bytes[j] == b'{' {
                j += 1;
                while j < len && bytes[j] != b'}' && bytes[j] != b'\n' {
                    j += next_char_len(code, j);
                }
                if j < len && bytes[j] == b'}' {
                    j += 1;
                }
            } else if is_ident_start(bytes[j]) {
                j += 1;
                while j < len && is_ident_continue(bytes[j]) {
                    j += 1;
                }
            } else if bytes[j].is_ascii_digit()
                || matches!(bytes[j], b'@' | b'*' | b'?' | b'#' | b'$')
            {
                j += 1;
            }
            if j > i + 1 {
                push_span(out, i, j, "attr");
                i = j;
                continue;
            }
        }
        if b.is_ascii_digit() {
            let end = scan_number(bytes, i);
            push_span(out, i, end, "num");
            i = end;
            continue;
        }
        if is_ident_start(b) {
            let mut j = i + 1;
            while j < len && (is_ident_continue(bytes[j]) || bytes[j] == b'-') {
                j += 1;
            }
            let word = &code[i..j];
            if BASH_KW.binary_search(&word).is_ok() {
                push_span(out, i, j, "kw");
            } else if BASH_BUILTINS.binary_search(&word).is_ok() {
                push_span(out, i, j, "fn");
            }
            i = j;
            continue;
        }
        if matches!(b, b'|' | b'&' | b'>' | b'<' | b'=' | b';') {
            let mut j = i + 1;
            if j < len && bytes[j] == b && matches!(b, b'|' | b'&' | b'>' | b'<') {
                j += 1;
            }
            push_span(out, i, j, "op");
            i = j;
            continue;
        }
        i += next_char_len(code, i);
    }
}

fn lex_markdown(code: &str, out: &mut Vec<HighlightSpan>) {
    let bytes = code.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;
    while i < len {
        let line_end = scan_line_end(bytes, i);
        let line = &code[i..line_end];
        let trimmed = line.trim_start_matches([' ', '\t']);
        if trimmed.starts_with("```") || trimmed.starts_with("~~~") {
            push_span(out, i, line_end, "attr");
        } else if trimmed.starts_with('#')
            && trimmed.trim_start_matches('#').starts_with([' ', '\t'])
        {
            push_span(out, i, line_end, "kw");
        } else if trimmed.starts_with('>') {
            push_span(out, i, line_end, "cmt");
        } else {
            // Highlight inline backtick code spans on normal lines.
            let mut p = i;
            while p < line_end {
                if bytes[p] == b'`' {
                    if let Some(rel) = code[p + 1..line_end].find('`') {
                        let end = p + 1 + rel + 1;
                        push_span(out, p, end, "str");
                        p = end;
                        continue;
                    }
                }
                p += next_char_len(code, p);
            }
        }
        i = if line_end < len { line_end + 1 } else { len };
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn render(lang: &str, code: &str) -> String {
        let mut out = String::new();
        highlight_html(lang, code, &mut out);
        out
    }

    fn strip_tags_unescape(html: &str) -> String {
        let mut out = String::new();
        let bytes = html.as_bytes();
        let mut i = 0;
        while i < bytes.len() {
            if bytes[i] == b'<' {
                while i < bytes.len() && bytes[i] != b'>' {
                    i += 1;
                }
                if i < bytes.len() {
                    i += 1;
                }
            } else {
                let start = i;
                while i < bytes.len() && bytes[i] != b'<' {
                    i += 1;
                }
                out.push_str(
                    &html[start..i]
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&amp;", "&"),
                );
            }
        }
        out
    }

    #[test]
    fn an_escaped_letter_of_any_alphabet_does_not_split() {
        for lang in [
            "yaml", "json", "bash", "kotlin", "python", "rust", "css", "sql", "html", "markdown",
        ] {
            for code in [
                "k: \"\\ж # x\" # y",
                "\"\\\\\\é\"",
                "'\\漢'",
                "\"\"\"\\😀\"\"\"",
            ] {
                let mut out = String::new();
                highlight_html(lang, code, &mut out);
                assert!(!out.is_empty());
            }
        }
    }

    #[test]
    fn keyword_tables_are_sorted_for_binary_search() {
        for table in [
            KOTLIN_KW,
            PYTHON_KW,
            PYTHON_TYPES,
            JS_KW,
            JS_TYPES,
            RUST_KW,
            RUST_TYPES,
            JAVA_KW,
            JAVA_TYPES,
            C_KW,
            C_TYPES,
            SQL_KW,
            SQL_TYPES,
            BASH_KW,
            BASH_BUILTINS,
        ] {
            for w in table.windows(2) {
                assert!(
                    w[0] < w[1],
                    "unsorted table entry: {:?} >= {:?}",
                    w[0],
                    w[1]
                );
            }
        }
    }

    #[test]
    fn highlights_all_supported_languages_and_preserves_exact_text() {
        let samples: &[(&str, &str, &[&str])] = &[
            (
                "kotlin",
                "// Unicode + Kotlin\nfun greet(name: String): String = \"Hello, $name!\"\nval x = 42\n",
                &[
                    "<span data-frog-syntax=\"cmt\">// Unicode + Kotlin</span>",
                    "<span data-frog-syntax=\"kw\">fun</span>",
                    "<span data-frog-syntax=\"fn\">greet</span>",
                    "<span data-frog-syntax=\"type\">String</span>",
                    "<span data-frog-syntax=\"str\">\"Hello, $name!\"</span>",
                    "<span data-frog-syntax=\"num\">42</span>",
                ],
            ),
            (
                "python",
                "from math import sqrt\n# Comment\nprint(sqrt(144))\n",
                &[
                    "<span data-frog-syntax=\"kw\">from</span>",
                    "<span data-frog-syntax=\"kw\">import</span>",
                    "<span data-frog-syntax=\"cmt\"># Comment</span>",
                    "<span data-frog-syntax=\"fn\">print</span>",
                    "<span data-frog-syntax=\"num\">144</span>",
                ],
            ),
            (
                "javascript",
                "const obj = { name: \"frog\", ok: true, count: 42 };\nconsole.log(obj.name);\n",
                &[
                    "<span data-frog-syntax=\"kw\">const</span>",
                    "<span data-frog-syntax=\"str\">\"frog\"</span>",
                    "<span data-frog-syntax=\"kw\">true</span>",
                    "<span data-frog-syntax=\"num\">42</span>",
                    "<span data-frog-syntax=\"fn\">log</span>",
                ],
            ),
            (
                "json",
                "{\"name\":\"frog\",\"enabled\":true,\"values\":[1,2,3],\"empty\":null}\n",
                &[
                    "<span data-frog-syntax=\"attr\">\"name\"</span>",
                    "<span data-frog-syntax=\"str\">\"frog\"</span>",
                    "<span data-frog-syntax=\"kw\">true</span>",
                    "<span data-frog-syntax=\"num\">1</span>",
                    "<span data-frog-syntax=\"kw\">null</span>",
                ],
            ),
            (
                "yaml",
                "name: Frog\nenabled: true\ncount: 7\nfeatures:\n  - markdown # inline\n",
                &[
                    "<span data-frog-syntax=\"attr\">name</span>",
                    "<span data-frog-syntax=\"kw\">true</span>",
                    "<span data-frog-syntax=\"num\">7</span>",
                    "<span data-frog-syntax=\"cmt\"># inline</span>",
                ],
            ),
            (
                "html",
                "<div class=\"example\">Not rendered &lt;</div>\n",
                &[
                    "<span data-frog-syntax=\"type\">div</span>",
                    "<span data-frog-syntax=\"attr\">class</span>",
                    "<span data-frog-syntax=\"str\">\"example\"</span>",
                ],
            ),
            (
                "diff",
                "@@ -1,2 +1,2 @@\n- old line\n+ new line\n unchanged\n",
                &[
                    "<span data-frog-syntax=\"attr\">@@ -1,2 +1,2 @@</span>",
                    "<span data-frog-syntax=\"del\">- old line</span>",
                    "<span data-frog-syntax=\"add\">+ new line</span>",
                ],
            ),
            (
                "bash",
                "# greeting\nprintf '%s\\n' \"$USER\"\n",
                &[
                    "<span data-frog-syntax=\"cmt\"># greeting</span>",
                    "<span data-frog-syntax=\"fn\">printf</span>",
                    "<span data-frog-syntax=\"str\">'%s\\n'</span>",
                    "<span data-frog-syntax=\"str\">\"$USER\"</span>",
                ],
            ),
            (
                "sql",
                "SELECT name, score FROM books WHERE score > 3 ORDER BY score DESC;\n",
                &[
                    "<span data-frog-syntax=\"kw\">SELECT</span>",
                    "<span data-frog-syntax=\"kw\">FROM</span>",
                    "<span data-frog-syntax=\"kw\">WHERE</span>",
                    "<span data-frog-syntax=\"num\">3</span>",
                    "<span data-frog-syntax=\"kw\">DESC</span>",
                ],
            ),
            (
                "rust",
                "#[derive(Debug)]\nfn main<'a>() { let x: usize = 10; println!(\"🐸\"); }\n",
                &[
                    "<span data-frog-syntax=\"attr\">#[derive(Debug)]</span>",
                    "<span data-frog-syntax=\"kw\">fn</span>",
                    "<span data-frog-syntax=\"attr\">'a</span>",
                    "<span data-frog-syntax=\"type\">usize</span>",
                    "<span data-frog-syntax=\"fn\">println!</span>",
                    "<span data-frog-syntax=\"str\">\"🐸\"</span>",
                ],
            ),
            (
                "java",
                "@Override public int size() { return 0; }\n",
                &[
                    "<span data-frog-syntax=\"attr\">@Override</span>",
                    "<span data-frog-syntax=\"kw\">public</span>",
                    "<span data-frog-syntax=\"type\">int</span>",
                    "<span data-frog-syntax=\"fn\">size</span>",
                ],
            ),
            (
                "cpp",
                "#include <vector>\nint main() { return 0; }\n",
                &[
                    "<span data-frog-syntax=\"attr\">#include</span>",
                    "<span data-frog-syntax=\"type\">int</span>",
                    "<span data-frog-syntax=\"kw\">return</span>",
                ],
            ),
            (
                "css",
                ".card { color: #3498db; padding: 12px; }\n",
                &[
                    "<span data-frog-syntax=\"type\">.card</span>",
                    "<span data-frog-syntax=\"attr\">color</span>",
                    "<span data-frog-syntax=\"num\">#3498db</span>",
                    "<span data-frog-syntax=\"num\">12px</span>",
                ],
            ),
            (
                "markdown",
                "# Title\n```js\nconst a = 1;\n```\nUse `code` here.\n",
                &[
                    "<span data-frog-syntax=\"kw\"># Title</span>",
                    "<span data-frog-syntax=\"attr\">```js</span>",
                    "<span data-frog-syntax=\"str\">`code`</span>",
                ],
            ),
        ];

        for &(lang, code, expected_snippets) in samples {
            let html = render(lang, code);
            for snippet in expected_snippets {
                assert!(
                    html.contains(snippet),
                    "lang={lang}: missing {snippet} in:\n{html}"
                );
            }
            assert_eq!(
                strip_tags_unescape(&html),
                code,
                "lang={lang}: lossless round-trip failed"
            );
        }
    }

    #[test]
    fn unknown_languages_and_long_unicode_lines_degrade_losslessly() {
        let long_line = format!("    Привет 🐸 {} <a & b>\n", "0123456789".repeat(30));
        for lang in [
            "",
            "text",
            "unknown-language-frog",
            "dataview",
            "tasks",
            "ad-note",
        ] {
            assert!(tokenize(lang, &long_line).is_empty());
            let html = render(lang, &long_line);
            assert!(!html.contains("<span"));
            assert_eq!(strip_tags_unescape(&html), long_line);
        }
        // Even a supported language with long Unicode line preserves 100% content.
        let kt_html = render("kt", &long_line);
        assert_eq!(strip_tags_unescape(&kt_html), long_line);
    }
}
