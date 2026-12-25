//! Recognizes chapter titles that stand on a line of their own.

use super::layout::display_width;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(super) enum Kind {
    /// Volumes, books, parts and acts, which hold chapters.
    Part,
    Chapter,
    /// A prologue or an afterword: a title only in a book that has numbered chapters.
    Unnumbered,
}

const MAX_WIDTH: usize = 80;

const PART_WORDS: &[&str] = &[
    "part",
    "book",
    "volume",
    "vol",
    "act",
    "часть",
    "книга",
    "том",
    "частина",
    "teil",
    "band",
    "partie",
    "tome",
    "livre",
    "parte",
    "libro",
    "volumen",
];
const CHAPTER_WORDS: &[&str] = &[
    "chapter",
    "chap",
    "глава",
    "раздел",
    "розділ",
    "kapitel",
    "chapitre",
    "capítulo",
    "capitulo",
    "capitolo",
    "hoofdstuk",
    "rozdział",
    "bölüm",
];
/// Beginnings of spelled-out numbers: "first", "twenty-one", "первая", "одинадцята".
const NUMBER_WORDS: &[&str] = &[
    "one",
    "two",
    "three",
    "four",
    "five",
    "six",
    "seven",
    "eight",
    "nine",
    "ten",
    "eleven",
    "twelve",
    "thirteen",
    "fifteen",
    "twenty",
    "thirty",
    "forty",
    "fifty",
    "sixty",
    "eighty",
    "ninety",
    "first",
    "second",
    "third",
    "fifth",
    "ninth",
    "twelfth",
    "перв",
    "втор",
    "трет",
    "четв",
    "пят",
    "шест",
    "седьм",
    "восьм",
    "девят",
    "десят",
    "одиннадц",
    "двенадц",
    "тринадц",
    "двадц",
    "тридц",
    "сорок",
    "перш",
    "друг",
    "п'ят",
    "п’ят",
    "шост",
    "сьом",
    "дев'ят",
    "дев’ят",
    "одинадц",
    "дванадц",
    "eins",
    "zwei",
    "drei",
    "erste",
    "zweite",
    "dritte",
    "premi",
    "deuxi",
    "troisi",
    "primer",
    "segund",
    "tercer",
    "prim",
    "terz",
];
const UNNUMBERED: &[&str] = &[
    "prologue",
    "epilogue",
    "preface",
    "foreword",
    "introduction",
    "afterword",
    "prolog",
    "epilog",
    "vorwort",
    "nachwort",
    "prólogo",
    "epílogo",
    "пролог",
    "эпилог",
    "предисловие",
    "послесловие",
    "введение",
    "епілог",
    "передмова",
    "післямова",
    "序章",
    "序",
    "序言",
    "前言",
    "楔子",
    "引子",
    "尾声",
    "尾聲",
    "后记",
    "後記",
    "终章",
    "終章",
    "プロローグ",
    "エピローグ",
    "まえがき",
    "あとがき",
    "프롤로그",
    "에필로그",
];

/// The line without the rules, stars and brackets that decorate titles.
pub(super) fn title(line: &str) -> &str {
    let bare = line.trim_matches(|ch: char| {
        ch.is_whitespace()
            || matches!(
                ch,
                '=' | '*' | '#' | '~' | '-' | '—' | '_' | '【' | '】' | '《' | '》'
            )
    });
    if bare.is_empty() {
        line.trim()
    } else {
        bare
    }
}

pub(super) fn classify(line: &str) -> Option<Kind> {
    if display_width(line) > MAX_WIDTH {
        return None;
    }
    let line = title(line);
    east_asian(line)
        .or_else(|| korean(line))
        .or_else(|| worded(line))
        .or_else(|| unnumbered(line).then_some(Kind::Unnumbered))
}

/// `第十二章 …`, `正文 第3回`, `卷一`.
fn east_asian(line: &str) -> Option<Kind> {
    let line = line.strip_prefix("正文").map_or(line, str::trim_start);
    if let Some(rest) = line.strip_prefix('卷') {
        let rest = after_number(rest.strip_prefix('之').unwrap_or(rest))?;
        return separated(rest).then_some(Kind::Part);
    }
    let rest = after_number(line.strip_prefix('第')?.trim_start())?.trim_start();
    let unit = rest.chars().next()?;
    let rest = &rest[unit.len_utf8()..];
    let (kind, needs_break) = match unit {
        '章' | '回' | '话' | '話' => (Kind::Chapter, false),
        // Everyday words too: 第三节课, 第一部分.
        '节' | '節' | '折' | '幕' => (Kind::Chapter, true),
        '卷' => (Kind::Part, false),
        '部' | '集' | '篇' | '册' | '冊' | '编' | '編' => (Kind::Part, true),
        _ => return None,
    };
    let sentence = rest.ends_with(['。', '，', '；', '、', ',', ';']);
    (!sentence && (!needs_break || separated(rest))).then_some(kind)
}

fn after_number(text: &str) -> Option<&str> {
    let rest = text.trim_start_matches(|ch: char| {
        ch.is_ascii_digit()
            || ('０'..='９').contains(&ch)
            || "零〇○一二两兩三四五六七八九十百千万萬廿卅".contains(ch)
    });
    (rest.len() < text.len()).then_some(rest)
}

/// `제1장`, `12화`.
fn korean(line: &str) -> Option<Kind> {
    let numbered = line.strip_prefix('제').map_or(line, str::trim_start);
    let rest = numbered.trim_start_matches(|ch: char| ch.is_ascii_digit());
    if rest.len() == numbered.len() {
        return None;
    }
    let rest = rest.trim_start();
    let unit = rest.chars().next()?;
    let kind = match unit {
        '장' | '화' => Kind::Chapter,
        '부' | '권' | '막' => Kind::Part,
        _ => return None,
    };
    separated(&rest[unit.len_utf8()..]).then_some(kind)
}

/// `Chapter 12. …`, `ГЛАВА ПЕРВАЯ`, `Part II — …`, `الفصل الأول`.
fn worded(line: &str) -> Option<Kind> {
    let lower = line.to_lowercase();
    if ["الفصل ", "الباب ", "פרק "]
        .iter()
        .any(|word| lower.starts_with(word))
    {
        return (lower.split_whitespace().count() <= 6 && !lower.ends_with(['.', '،']))
            .then_some(Kind::Chapter);
    }
    let (word, rest) = lower.split_once(|ch: char| ch.is_whitespace() || ch == '.')?;
    let kind = if CHAPTER_WORDS.contains(&word) {
        Kind::Chapter
    } else if PART_WORDS.contains(&word) {
        Kind::Part
    } else {
        return None;
    };
    let rest = rest.trim_start_matches(['.', ' ', '№', '\u{a0}']);
    let end = rest
        .find(|ch: char| ch.is_whitespace() || ".:;,—–)|".contains(ch))
        .unwrap_or(rest.len());
    let (number, rest) = rest.split_at(end);
    if !is_number(number) {
        return None;
    }
    // "Part two of the plan was simple." is a sentence, "Part two. The plan." is a title.
    let prose = rest.starts_with(char::is_whitespace) && rest.ends_with(['.', ',', ';', ':']);
    (!prose && !rest.starts_with([',', ';'])).then_some(kind)
}

fn is_number(word: &str) -> bool {
    let digits = word.trim_end_matches(|ch: char| ch.is_alphabetic());
    if word.starts_with(|ch: char| ch.is_ascii_digit()) {
        return digits.chars().all(|ch| ch.is_ascii_digit() || ch == '-')
            && word.len() - digits.len() <= 4;
    }
    let roman = !word.is_empty() && word.chars().all(|ch| "ivxlcdmіх".contains(ch));
    roman || NUMBER_WORDS.iter().any(|start| word.starts_with(start))
}

fn unnumbered(line: &str) -> bool {
    let lower = line.to_lowercase();
    let word = lower
        .split([' ', '\u{3000}', ':', '：', '.'])
        .next()
        .unwrap_or_default();
    let whole = lower.trim_end_matches(['.', ':', '：']);
    if whole.starts_with("番外") {
        return whole.chars().count() <= 20 && !whole.ends_with(['。', '，']);
    }
    // Western titles stand alone; Chinese ones may carry a name after a space.
    UNNUMBERED.contains(&whole)
        || (!word.is_ascii()
            && word.chars().count() <= 2
            && word.chars().all(|ch| ch >= '\u{4e00}')
            && UNNUMBERED.contains(&word)
            && whole.chars().count() <= 20)
}

fn separated(rest: &str) -> bool {
    rest.is_empty()
        || (rest.starts_with(|ch: char| ch.is_whitespace() || ":：、.．·—-(（|".contains(ch))
            && !rest.ends_with(['。', '，', ',', ';', '；']))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn titles_are_told_from_sentences() {
        for line in [
            "第一章 风起",
            "第12章",
            "第一百二十三回　大闹天宫",
            "正文 第3章 归来",
            "【第五章】",
            "第十话 再会",
            "제1장 시작",
            "12화",
            "Chapter 1",
            "CHAPTER XII.",
            "Chapter 3: The Hole",
            "Chapter Twenty-One",
            "Глава 1",
            "ГЛАВА ПЕРВАЯ",
            "Глава 7. Начало.",
            "Розділ II",
            "=== Chapter 4 ===",
            "Kapitel 5",
            "الفصل الأول",
        ] {
            assert_eq!(classify(line), Some(Kind::Chapter), "{line}");
        }
        for line in [
            "第二卷 江湖",
            "第一部",
            "卷三",
            "Part II",
            "BOOK ONE",
            "Часть вторая",
            "Том 3",
        ] {
            assert_eq!(classify(line), Some(Kind::Part), "{line}");
        }
        for line in [
            "Prologue",
            "Эпилог",
            "楔子",
            "序章 雪夜",
            "番外 春天",
            "プロローグ",
        ] {
            assert_eq!(classify(line), Some(Kind::Unnumbered), "{line}");
        }
        for line in [
            "第一章讲的是他小时候的事。",
            "第三节课他睡着了",
            "第一部分内容",
            "第一次见面",
            "序幕拉开了",
            "Part two of the plan was simple.",
            "Part of the reason",
            "Book it now",
            "Chapter and verse",
            "Глава семьи молчал",
            "Часть денег пропала",
            "Том вышел из дома",
            "Act natural",
            "Introduction to algebra",
            "12 화살이 날아왔다",
        ] {
            assert_eq!(classify(line), None, "{line}");
        }
    }
}
