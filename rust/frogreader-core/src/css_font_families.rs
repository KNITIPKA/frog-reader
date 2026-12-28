//! Which font of a `font-family` list the book is set in. `CssFontFamilies.kt` does the same.

use std::collections::HashSet;

/// Families the app has itself, apart from those of the book.
const BUNDLED: [&str; 12] = [
    "literata",
    "ibm plex sans",
    "ibm plex sans var",
    "times",
    "times new roman",
    "liberation serif",
    "arial",
    "helvetica",
    "liberation sans",
    "courier",
    "courier new",
    "liberation mono",
];

const CURSIVE: [&str; 6] = [
    "corsiva",
    "brush script",
    "handwriting",
    "zapfino",
    "snell",
    "edwardian script",
];
const MONOSPACE: [&str; 9] = [
    "consola",
    "courier",
    "menlo",
    "monaco",
    "typewriter",
    "source code",
    "fira code",
    "lucida console",
    "andale mono",
];
const SANS_SERIF: [&str; 25] = [
    "sans",
    "arial",
    "helvetica",
    "verdana",
    "tahoma",
    "calibri",
    "trebuchet",
    "segoe",
    "futura",
    "frutiger",
    "univers",
    "myriad",
    "roboto",
    "lucida grande",
    "century gothic",
    "franklin gothic",
    "avenir",
    "optima",
    "candara",
    "corbel",
    "geneva",
    "lato",
    "montserrat",
    "san francisco",
    "system-ui",
];
const SERIF: [&str; 26] = [
    "serif",
    "times",
    "georgia",
    "garamond",
    "palatino",
    "book antiqua",
    "cambria",
    "constantia",
    "minion",
    "caslon",
    "baskerville",
    "bookman",
    "schoolbook",
    "bodoni",
    "didot",
    "sabon",
    "charter",
    "charis",
    "gentium",
    "merriweather",
    "hoefler",
    "goudy",
    "bembo",
    "plantin",
    "perpetua",
    "bookerly",
];

/// The first font of the list that there is: a missing one is passed over for the next, down to
/// the general kind at the end. When there is none at all, the kind of a well-known font stands
/// for it. `None` leaves the declaration alone.
pub(crate) fn available(names: &[String], embedded: &HashSet<String>) -> Option<String> {
    names
        .iter()
        .find(|name| {
            embedded.contains(*name)
                || BUNDLED.contains(&name.as_str())
                || matches!(
                    name.as_str(),
                    "serif" | "sans-serif" | "monospace" | "cursive"
                )
        })
        .cloned()
        .or_else(|| {
            names
                .iter()
                .find_map(|name| kind_of(name))
                .map(str::to_owned)
        })
}

/// Whether a declared list stands for text in letters of one width.
pub(crate) fn is_monospace(value: &str) -> bool {
    value.split(',').any(|name| name.trim() == "monospace")
}

fn kind_of(name: &str) -> Option<&'static str> {
    let has = |known: &[&str]| known.iter().any(|part| name.contains(part));
    let mono = name
        .split([' ', '-', '_'])
        .any(|word| word.ends_with("mono") || word == "monospace");
    if has(&CURSIVE) {
        Some("cursive")
    } else if mono || has(&MONOSPACE) {
        Some("monospace")
    } else if has(&SANS_SERIF) {
        Some("sans-serif")
    } else if has(&SERIF) {
        Some("serif")
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn family(names: &[&str]) -> Option<String> {
        let names: Vec<String> = names.iter().map(|name| (*name).to_owned()).collect();
        available(
            &names,
            &HashSet::from(["book face".to_owned(), "ubuntu mono".to_owned()]),
        )
    }

    #[test]
    fn missing_fonts_give_way_to_the_next_in_the_list() {
        assert_eq!(
            family(&["blackmoor let", "cursive"]).as_deref(),
            Some("cursive")
        );
        assert_eq!(
            family(&["missing", "book face", "serif"]).as_deref(),
            Some("book face")
        );
        assert_eq!(
            family(&["georgia", "times new roman"]).as_deref(),
            Some("times new roman")
        );
        assert_eq!(
            family(&["consolas", "monospace"]).as_deref(),
            Some("monospace")
        );
        assert_eq!(
            family(&["ubuntu mono", "monospace"]).as_deref(),
            Some("ubuntu mono")
        );
    }

    #[test]
    fn a_well_known_font_that_is_missing_keeps_its_kind() {
        for (name, kind) in [
            ("georgia", Some("serif")),
            ("minionpro-regular", Some("serif")),
            ("verdana", Some("sans-serif")),
            ("noto sans", Some("sans-serif")),
            ("ms reference sans serif", Some("sans-serif")),
            ("consolas", Some("monospace")),
            ("noto sans mono", Some("monospace")),
            ("robotomono", Some("monospace")),
            ("monotype corsiva", Some("cursive")),
            ("blackmoor let", None),
            ("inherit", None),
            ("initial", None),
        ] {
            assert_eq!(family(&[name]).as_deref(), kind, "{name}");
        }
        assert_eq!(family(&["unknown", "garamond"]).as_deref(), Some("serif"));
    }

    #[test]
    fn only_the_generic_name_marks_code() {
        assert!(is_monospace("consolas, monospace"));
        assert!(!is_monospace("my monospace face"));
    }
}
