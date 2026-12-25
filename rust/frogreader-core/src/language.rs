//! Guesses a book's language from its script when the file does not name one.
//! Mirrors `LanguageTag.detect` in Kotlin.

const SAMPLE_UTF16: usize = 2000;

#[derive(Default)]
pub(crate) struct LanguageSampler {
    sample_u16_len: usize,
    letters: usize,
    cyrillic: usize,
    arabic: usize,
    hebrew: usize,
    ukrainian: usize,
    han: usize,
    kana: usize,
    hangul: usize,
}

impl LanguageSampler {
    pub(crate) fn is_full(&self) -> bool {
        self.sample_u16_len >= SAMPLE_UTF16
    }

    /// Adds one block of text and the space that follows it.
    pub(crate) fn observe(&mut self, text: &str) {
        for ch in text.chars() {
            self.sample_u16_len += ch.len_utf16();
            if (ch as u32) > 0xFFFF || !ch.is_alphabetic() {
                continue;
            }
            self.letters += 1;
            match ch {
                '\u{0400}'..='\u{04FF}' => self.cyrillic += 1,
                '\u{0600}'..='\u{06FF}'
                | '\u{0750}'..='\u{077F}'
                | '\u{08A0}'..='\u{08FF}'
                | '\u{FB50}'..='\u{FDFF}'
                | '\u{FE70}'..='\u{FEFF}' => self.arabic += 1,
                '\u{0590}'..='\u{05FF}' | '\u{FB1D}'..='\u{FB4F}' => self.hebrew += 1,
                '\u{3400}'..='\u{4DBF}' | '\u{4E00}'..='\u{9FFF}' | '\u{F900}'..='\u{FAFF}' => {
                    self.han += 1;
                }
                '\u{3040}'..='\u{30FF}' => self.kana += 1,
                '\u{1100}'..='\u{11FF}' | '\u{3130}'..='\u{318F}' | '\u{AC00}'..='\u{D7AF}' => {
                    self.hangul += 1;
                }
                _ => {}
            }
            if matches!(ch, 'і' | 'ї' | 'є' | 'ґ' | 'І' | 'Ї' | 'Є' | 'Ґ') {
                self.ukrainian += 1;
            }
        }
        self.sample_u16_len += 1;
    }

    pub(crate) fn finish(&self) -> Option<&'static str> {
        if self.letters < 40 {
            return None;
        }
        let most = |count: usize| count * 10 >= self.letters * 6;
        let east_asian = self.han + self.kana + self.hangul;
        if most(self.arabic) {
            Some("ar")
        } else if most(self.hebrew) {
            Some("he")
        } else if most(self.cyrillic) {
            Some(if self.ukrainian >= 3 { "uk" } else { "ru" })
        } else if !most(east_asian) {
            None
        } else if self.hangul > self.han + self.kana {
            Some("ko")
        } else if self.kana * 20 >= east_asian {
            // Japanese prose always carries kana; Chinese never does.
            Some("ja")
        } else {
            Some("zh")
        }
    }
}

/// The language to read a book in. What the file declares wins unless its text is plainly in another
/// script: converters often leave "en" in an Arabic book, and its pages would then turn the wrong way.
/// `declared` is a normalized tag.
pub(crate) fn resolve_language(declared: Option<String>, detected: Option<&str>) -> Option<String> {
    let Some(tag) = declared else {
        return detected.map(str::to_owned);
    };
    let contradicted = match detected {
        None => false,
        Some("ar" | "he") => !crate::fb2_stream::body::is_rtl_language(&tag),
        Some(_) => matches!(
            tag.split('-').next().unwrap_or_default(),
            // Languages converters write by default, all in Latin script, and "unknown".
            "en" | "de"
                | "fr"
                | "es"
                | "it"
                | "pt"
                | "nl"
                | "pl"
                | "cs"
                | "sv"
                | "da"
                | "no"
                | "nb"
                | "fi"
                | "ro"
                | "hu"
                | "tr"
                | "id"
                | "vi"
                | "und"
                | "mul"
                | "mis"
                | "zxx"
        ),
    };
    if contradicted {
        detected.map(str::to_owned)
    } else {
        Some(tag)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_wrong_declared_language_gives_way_to_the_text() {
        let resolve =
            |declared: &str, detected| resolve_language(Some(declared.to_owned()), detected);
        assert_eq!(resolve("en", Some("ar")).as_deref(), Some("ar"));
        assert_eq!(resolve("ru", Some("he")).as_deref(), Some("he"));
        assert_eq!(resolve("en-us", Some("ru")).as_deref(), Some("ru"));
        assert_eq!(resolve("und", Some("zh")).as_deref(), Some("zh"));
        assert_eq!(resolve("fa", Some("ar")).as_deref(), Some("fa"));
        assert_eq!(resolve("yi", Some("he")).as_deref(), Some("yi"));
        assert_eq!(resolve("bg", Some("ru")).as_deref(), Some("bg"));
        assert_eq!(resolve("en", None).as_deref(), Some("en"));
        assert_eq!(resolve_language(None, Some("ar")).as_deref(), Some("ar"));
        assert_eq!(resolve_language(None, None), None);
    }

    fn detect(text: &str) -> Option<&'static str> {
        let mut sampler = LanguageSampler::default();
        sampler.observe(text);
        sampler.finish()
    }

    #[test]
    fn names_a_language_only_when_its_script_is_clear() {
        assert_eq!(
            detect(&"他站在窗前，望着远处的山峦。".repeat(5)),
            Some("zh")
        );
        assert_eq!(
            detect(&"吾輩は猫である。名前はまだ無い。".repeat(5)),
            Some("ja")
        );
        assert_eq!(
            detect(&"그는 창가에 서서 산을 바라보았다.".repeat(5)),
            Some("ko")
        );
        assert_eq!(detect(&"Он стоял у окна и смотрел. ".repeat(5)), Some("ru"));
        assert_eq!(
            detect(&"Він стояв біля вікна і дивився. ".repeat(5)),
            Some("uk")
        );
        assert_eq!(detect(&"وقف بجانب النافذة ينظر. ".repeat(5)), Some("ar"));
        assert_eq!(detect(&"He stood by the window. ".repeat(5)), None);
        assert_eq!(detect("Он"), None);
    }
}
