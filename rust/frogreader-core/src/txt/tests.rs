use super::*;

fn book(text: &str) -> FrbBookContent {
    parse(text.as_bytes().to_vec(), None).unwrap()
}

/// Every element as text: `# ` marks a heading, `| ` kept lines, `~` a gap.
fn outline(content: &FrbBookContent) -> Vec<String> {
    content
        .chapters
        .iter()
        .flat_map(|chapter| &chapter.elements)
        .map(|element| match element {
            FrbContentElement::Heading { styled_text, .. } => format!("# {}", styled_text.text),
            FrbContentElement::Paragraph {
                text, block: None, ..
            } => text.text.clone(),
            FrbContentElement::Paragraph { text, .. } => format!("| {}", text.text),
            _ => "~".to_owned(),
        })
        .collect()
}

fn longest(content: &FrbBookContent) -> usize {
    outline(content)
        .iter()
        .map(|it| it.chars().count())
        .max()
        .unwrap()
}

const CHINESE: &str =
    "他站在窗前，望着远处的山峦，心中涌起一阵难以言说的惆怅。昨日的风雨已经过去。";
const RUSSIAN: &str = "Он стоял у окна и смотрел на далёкие горы, а вчерашний дождь уже прошёл.";

#[test]
fn a_chinese_novel_without_blank_lines_becomes_separate_paragraphs() {
    let text = format!(
        "第一章 风起\n{0}\n　　“你来了。”\n　　{1}\n第二章 云涌\n{0}\n",
        format!("　　{CHINESE}\n").repeat(30),
        CHINESE
    );
    let content = book(&text);
    assert_eq!(content.language.as_deref(), Some("zh"));
    assert_eq!(content.chapters.len(), 2);
    assert_eq!(content.chapters[1].title.as_deref(), Some("第二章 云涌"));
    assert_eq!(content.navigation.len(), 2);
    let outline = outline(&content);
    assert_eq!(outline[0], "# 第一章 风起");
    assert_eq!(outline[1], CHINESE);
    assert!(outline.contains(&"“你来了。”".to_owned()));
}

#[test]
fn wrapped_prose_is_joined_and_verse_is_not() {
    let prose = "It was the best of times, it was the worst of times, it was the age\n\
                 of wisdom, it was the age of foolishness, it was the epoch of belief,\n\
                 it was the epoch of incredulity, it was the season of Light, it was\n\
                 the season of Darkness.\n\n";
    let verse = "    Shall I compare thee\n    To a summer's day?\n    Thou art more lovely\n\n";
    let content = book(&format!("{0}{0}{0}{verse}{0}", prose));
    let outline = outline(&content);
    assert!(outline[0].starts_with(
        "It was the best of times, it was the worst of times, it was the age of wisdom"
    ));
    assert!(!outline[0].contains('\n'));
    assert_eq!(
        outline[3],
        "| Shall I compare thee\n    To a summer's day?\n    Thou art more lovely"
            .replace("| ", "|     ")
    );
    assert_eq!(outline.len(), 5);
}

#[test]
fn a_whole_book_of_verse_keeps_its_lines_and_stanzas() {
    let stanza = "Мой дядя самых честных правил,\nКогда не в шутку занемог,\nОн уважать себя заставил\nИ лучше выдумать не мог\n\n";
    assert_eq!(
        outline(&book(&stanza.repeat(2))),
        vec![
            format!("| {}", stanza.trim()),
            "~".into(),
            format!("| {}", stanza.trim())
        ]
    );
}

#[test]
fn cut_words_are_joined_only_where_the_file_cuts_words() {
    let cut = "Он стоял у окна и смотрел на далёкие горы, а вчерашний дождь уже про-\n\
               шёл, и только лужи во дворе ещё напоминали о нём и о той страшной но-\n\
               чи, когда ветер сорвал с крыши последний лист железа и унёс его к ре-\n\
               ке, где его потом и нашли мальчишки.\n\n";
    let outline_cut = outline(&book(&cut.repeat(3)));
    assert!(outline_cut[0].contains("уже прошёл, и только"));
    assert!(outline_cut[0].contains("страшной ночи, когда"));
}

#[test]
fn chinese_wrapped_at_a_fixed_width_joins_without_spaces() {
    let sentence: Vec<char> = CHINESE.repeat(6).chars().collect();
    let wrapped: String = sentence
        .chunks(35)
        .map(|line| line.iter().collect::<String>() + "\n")
        .collect();
    let outline = outline(&book(&format!("{wrapped}\n{wrapped}\n{wrapped}")));
    assert_eq!(outline, vec![CHINESE.repeat(6); 3]);
}

#[test]
fn notes_and_lists_stay_as_typed() {
    assert_eq!(
        outline(&book("Shopping\n- milk\n- bread\n  - rye\n\nCall mum")),
        vec!["| Shopping\n- milk\n- bread\n  - rye", "Call mum"]
    );
}

#[test]
fn a_rare_blank_line_is_a_scene_break() {
    let scene = format!("{RUSSIAN}\n").repeat(12);
    let outline = outline(&book(&format!("{scene}\n{scene}")));
    assert_eq!(outline.len(), 25);
    assert_eq!(outline[12], "~");
}

#[test]
fn a_table_of_contents_is_not_a_run_of_empty_chapters() {
    let list: String = (1..=9).map(|n| format!("Глава {n}\n")).collect();
    let body: String = (1..=9)
        .map(|n| format!("Глава {n}\n{}", format!("{RUSSIAN}\n").repeat(4)))
        .collect();
    let content = book(&(list + &body));
    let titles: Vec<_> = content
        .navigation
        .iter()
        .map(|it| it.title.as_str())
        .collect();
    assert_eq!(titles.len(), 9);
    assert_eq!(titles[0], "Глава 1");
    assert_eq!(content.chapters.len(), 10);
}

#[test]
fn a_part_shares_a_chapter_with_its_first_title() {
    let body = format!("{RUSSIAN}\n").repeat(4);
    let content = book(&format!(
        "Часть первая\nГлава 1\n{body}Глава 2\n{body}Часть вторая\nГлава 3\n{body}"
    ));
    assert_eq!(content.chapters.len(), 3);
    let depths: Vec<_> = content.navigation.iter().map(|it| it.depth).collect();
    assert_eq!(depths, vec![0, 1, 1, 0, 1]);
}

#[test]
fn no_block_grows_with_the_book() {
    for text in [
        CHINESE.repeat(20_000),
        RUSSIAN.repeat(8_000),
        "word ".repeat(200_000),
        "x".repeat(1_000_000),
        "漢".repeat(400_000),
        "🐸".repeat(100_000),
        format!("{}\n", "слово").repeat(100_000),
        format!("  {RUSSIAN}\n").repeat(9_000),
        "a\n\n".repeat(200_000),
    ] {
        let content = book(&text);
        assert!(longest(&content) <= 6_100, "{}", longest(&content));
        let typed: usize = text.chars().filter(|ch| !ch.is_whitespace()).count();
        let kept: usize = outline(&content)
            .iter()
            .flat_map(|it| it.trim_start_matches("| ").chars())
            .filter(|ch| !ch.is_whitespace())
            .count();
        assert_eq!(kept, typed);
        for chapter in &content.chapters {
            let size: usize = chapter
                .elements
                .iter()
                .map(|it| match it {
                    FrbContentElement::Paragraph { text, .. } => text.text.len(),
                    _ => 0,
                })
                .sum();
            assert!(size <= MAX_CHAPTER_BYTES + 24_000);
        }
    }
}

mod encodings {
    use super::super::decode::{decode_text, ERR_BINARY, ERR_EMPTY};
    use super::{CHINESE, RUSSIAN};
    use encoding_rs::*;

    fn legacy(encoding: &'static Encoding, text: &str) -> Vec<u8> {
        let (bytes, _, lossy) = encoding.encode(text);
        assert!(!lossy, "{}", encoding.name());
        bytes.into_owned()
    }

    #[test]
    fn legacy_encodings_are_recognized_from_the_text() {
        let japanese = "吾輩は猫である。名前はまだ無い。どこで生れたかとんと見当がつかぬ。";
        let korean = "그는 창가에 서서 먼 산을 바라보았다. 어제의 비바람은 이미 지나갔다.";
        let traditional = "他站在窗前，望著遠處的山巒，心中湧起一陣難以言說的惆悵。";
        let arabic = "وقف بجانب النافذة ينظر إلى الجبال البعيدة، وكانت عاصفة الأمس قد مرت.";
        let greek = "Στεκόταν στο παράθυρο και κοιτούσε τα μακρινά βουνά, η χθεσινή βροχή πέρασε.";
        let hebrew = "הוא עמד ליד החלון והביט בהרים הרחוקים, והסערה של אתמול כבר חלפה.";
        let polish = "Stał przy oknie i patrzył na odległe góry, a wczorajsza burza już minęła, śnieg też się skończył.";
        let french = "Il était près de la fenêtre et regardait les montagnes; la tempête d'été était déjà passée.";
        let ukrainian =
            "Він стояв біля вікна і дивився на далекі гори, а вчорашній дощ уже минув, її не було.";
        for (encoding, text) in [
            (GB18030, CHINESE),
            (GBK, CHINESE),
            (BIG5, traditional),
            (SHIFT_JIS, japanese),
            (EUC_JP, japanese),
            (ISO_2022_JP, japanese),
            (EUC_KR, korean),
            (WINDOWS_1251, RUSSIAN),
            (WINDOWS_1251, ukrainian),
            (KOI8_U, RUSSIAN),
            (IBM866, RUSSIAN),
            (WINDOWS_1256, arabic),
            (WINDOWS_1253, greek),
            (WINDOWS_1255, hebrew),
            (WINDOWS_1250, polish),
            (WINDOWS_1252, french),
        ] {
            let text = text.repeat(4);
            assert_eq!(
                decode_text(&legacy(encoding, &text)).unwrap(),
                text,
                "{}",
                encoding.name()
            );
        }
        // Characters only GB18030 has take four bytes.
        let rare = format!("{CHINESE}㐀㐁𠀀");
        assert_eq!(decode_text(&legacy(GB18030, &rare)).unwrap(), rare);
    }

    #[test]
    fn short_russian_notes_stay_russian() {
        for text in [
            "Привет",
            "Купить хлеб",
            "Привет, мир!",
            "СПИСОК ДЕЛ",
            "Ёлка и её шишки",
            "Її гори",
        ] {
            assert_eq!(decode_text(&legacy(WINDOWS_1251, text)).unwrap(), text);
        }
        assert_eq!(
            decode_text(&legacy(GBK, "你好，世界")).unwrap(),
            "你好，世界"
        );
    }

    #[test]
    fn unicode_is_read_with_and_without_a_mark() {
        for text in [CHINESE, RUSSIAN, "Hello, world. A plain line."] {
            let text = format!("{text}\n1 2 3\n").repeat(3);
            let le: Vec<u8> = text.encode_utf16().flat_map(u16::to_le_bytes).collect();
            let be: Vec<u8> = text.encode_utf16().flat_map(u16::to_be_bytes).collect();
            let wide: Vec<u8> = text
                .chars()
                .flat_map(|ch| (ch as u32).to_le_bytes())
                .collect();
            for bytes in [
                text.clone().into_bytes(),
                [b"\xef\xbb\xbf", text.as_bytes()].concat(),
                [b"\xff\xfe", &le[..]].concat(),
                [b"\xfe\xff", &be[..]].concat(),
                [b"\xff\xfe\x00\x00", &wide[..]].concat(),
                le,
                be,
            ] {
                assert_eq!(decode_text(&bytes).unwrap(), text);
            }
        }
    }

    #[test]
    fn damage_costs_a_character_and_not_the_book() {
        let text = CHINESE.repeat(3);
        let cut = &text.as_bytes()[..text.len() - 1];
        assert!(decode_text(cut).unwrap().starts_with(CHINESE));
        assert_eq!(decode_text(b"The end.\x1a").unwrap(), "The end.");
        let mut stray = "Plain text. ".repeat(20).into_bytes();
        stray[40] = 0x01;
        assert!(decode_text(&stray).unwrap().starts_with("Plain text."));
        let mut scratched = legacy(GB18030, &format!("{CHINESE}\n").repeat(2_000));
        let middle = scratched.len() / 2;
        scratched[middle..middle + 3].copy_from_slice(b"\xff\xff\x80");
        assert!(decode_text(&scratched)
            .unwrap()
            .ends_with(&format!("{CHINESE}\n")));
        let mut glued = legacy(GB18030, &text);
        glued.truncate(glued.len() - 1);
        assert!(decode_text(&glued).unwrap().starts_with(CHINESE));
    }

    #[test]
    fn files_that_are_not_text_are_refused() {
        let noise: Vec<u8> = (0_u32..4_000)
            .map(|n| (n.wrapping_mul(2_654_435_761) >> 13) as u8)
            .collect();
        assert_eq!(decode_text(&noise), Err(ERR_BINARY.into()));
        assert_eq!(decode_text(b"hello\x00world"), Err(ERR_BINARY.into()));
        for blank in [&b""[..], b" \n\t\x0c\r ", b"\xef\xbb\xbf", b"\xff\xfe\n\0"] {
            assert_eq!(decode_text(blank), Err(ERR_EMPTY.into()));
        }
    }

    #[test]
    fn every_kind_of_line_end_becomes_one() {
        assert_eq!(
            decode_text("a\r\nb\rc\u{0c}d\u{2028}e\u{85}f".as_bytes()).unwrap(),
            "a\nb\nc\nd\ne\nf"
        );
    }
}

#[test]
fn a_written_book_opens_and_can_be_searched() {
    let dir = std::env::temp_dir().join(format!("txt-frb-{}", std::process::id()));
    let dest = dir.join("book.frb");
    let _ = std::fs::remove_dir_all(&dir);
    let body = format!("{RUSSIAN}\n").repeat(5);
    let text = format!("Глава 1\n{body}Глава 2\n{body}");
    let source = dir.join("book.txt");
    std::fs::create_dir_all(&dir).unwrap();
    std::fs::write(&source, text).unwrap();
    write_frb(&source, &dest, b"identity", None).unwrap();
    assert!(write_frb(&source, &dest, b"identity", None).is_err());

    let mut reader = crate::frb::Reader::open(&dest, b"identity").unwrap();
    let chapter = reader.read_block_bytes(3).unwrap();
    let found = crate::book_search::search_frb_chapter_payload(
        &chapter,
        1,
        6,
        Some(6),
        "далёкие",
        false,
        10,
    )
    .unwrap();
    assert_eq!(found.total_count, 5);
    let _ = std::fs::remove_dir_all(&dir);
}

/// Hostile and broken files: whatever the bytes, parsing ends with a book or an error.
#[test]
fn random_damage_never_panics_or_grows() {
    let mut state = 0x9e37_79b9_u32;
    let mut random = move || {
        state ^= state << 13;
        state ^= state >> 17;
        state ^= state << 5;
        state as usize
    };
    let seeds: Vec<Vec<u8>> = vec![
        format!("第一章 风起\n　　{CHINESE}\n\n")
            .repeat(8)
            .into_bytes(),
        encoding_rs::GB18030
            .encode(&CHINESE.repeat(8))
            .0
            .into_owned(),
        format!("Глава 1\n{RUSSIAN}\n— Да?\n")
            .repeat(8)
            .into_bytes(),
        RUSSIAN
            .repeat(4)
            .encode_utf16()
            .flat_map(u16::to_le_bytes)
            .collect(),
        "e\u{301}\u{302}\u{202e}\u{200b}\u{feff}\r\u{85}-\n"
            .repeat(60)
            .into_bytes(),
    ];
    for round in 0..6_000 {
        let mut bytes = seeds[round % seeds.len()].clone();
        for _ in 0..1 + random() % 24 {
            let at = random() % bytes.len();
            match random() % 5 {
                0 => bytes[at] = random() as u8,
                1 => {
                    bytes.remove(at);
                }
                2 => bytes.insert(at, [0, 0x0a, 0x0d, 0x1b, 0x2d, 0xff][random() % 6]),
                3 => bytes.truncate(at.max(8)),
                _ => bytes.extend_from_within(at..(at + random() % 40).min(bytes.len())),
            }
        }
        if let Ok(content) = parse(bytes.clone(), None) {
            let size: usize = outline(&content).iter().map(String::len).sum();
            assert!(size <= bytes.len() * 4 + 64);
        }
    }
}
