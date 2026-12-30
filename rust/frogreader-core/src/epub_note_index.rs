//! Footnotes of a whole EPUB, found before its documents are mapped.
//!
//! See [`crate::note_links`] for how a link is judged. This module reads the documents: only those
//! that hold links with a fragment, and those that such links lead to, are parsed at all.

use super::{
    chapter_charset, chapter_markup, extract_entry_exact, open_archive_with_directory,
    open_worker_archive, parent_dir, resolve_link_key, validate_archive_entry, ArchiveDirectory,
    EpubLimits, DTBOOK_MEDIA_TYPE,
};
use crate::note_links::{
    judge_document, scan_document, DocNotes, DocScan, NoteSpan, NoteUse, Place,
};
use std::collections::{HashMap, HashSet};
use std::fs::File;
use std::io::BufReader;
use std::path::Path;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::Mutex;
use zip::ZipArchive;

type Archive = ZipArchive<BufReader<File>>;

/// A document of the reading order.
#[derive(Clone, Debug, PartialEq, Eq)]
pub(crate) struct SpineDocument {
    pub path: String,
    pub dtbook: bool,
}

impl SpineDocument {
    pub(crate) fn new(path: &str, media_type: &str) -> Self {
        Self {
            path: path.to_owned(),
            dtbook: media_type.eq_ignore_ascii_case(DTBOOK_MEDIA_TYPE),
        }
    }
}

/// Which links of a book are notes and how much text each note has.
#[derive(Debug, Default, PartialEq, Eq)]
pub(crate) struct EpubNoteIndex {
    documents: HashMap<String, DocNotes>,
    spans: HashMap<String, HashMap<String, NoteSpan>>,
}

impl EpubNoteIndex {
    /// Verdict for a link of `document`; `None` when the book has no such target.
    pub(crate) fn note_use(&self, document: &str, key: &str, text: &str) -> Option<NoteUse> {
        self.documents.get(document)?.note_use(key, text)
    }

    /// Notes that stand in `document`, by id.
    pub(crate) fn notes_in(&self, document: &str) -> Option<&HashMap<String, NoteSpan>> {
        self.spans.get(document)
    }
}

/// True when some `href` of the markup has a fragment. Books without one need no scan.
fn links_to_fragment(markup: &str) -> bool {
    let bytes = markup.as_bytes();
    let mut from = 0;
    while let Some(found) = markup[from..].find("href") {
        let mut at = from + found + 4;
        while bytes
            .get(at)
            .is_some_and(|b| b.is_ascii_whitespace() || *b == b'=')
        {
            at += 1;
        }
        let quote = match bytes.get(at) {
            Some(&quote @ (b'"' | b'\'')) => {
                at += 1;
                quote
            }
            Some(_) => b'>',
            None => return false,
        };
        while let Some(&byte) = bytes.get(at) {
            if byte == quote || byte == b'<' {
                break;
            }
            if byte == b'#' {
                return true;
            }
            at += 1;
        }
        // The next search starts where this value ended, or long text would be read again and again.
        from = at;
    }
    false
}

struct Reader<'a> {
    dir: &'a ArchiveDirectory,
    limits: &'a EpubLimits,
    documents: &'a [SpineDocument],
}

impl Reader<'_> {
    fn markup(&self, archive: &mut Archive, index: usize) -> Option<String> {
        let entry = self.dir.lookup(&self.documents[index].path)?;
        validate_archive_entry(
            entry,
            self.limits.max_chapter_bytes,
            "EPUB notes",
            self.limits,
        )
        .ok()?;
        let mut bytes = Vec::new();
        bytes.try_reserve_exact(entry.size as usize).ok()?;
        extract_entry_exact(archive, entry, &mut bytes).ok()?;
        chapter_charset::decode(&bytes).map(|text| text.to_string())
    }

    fn scan(&self, index: usize, markup: &str) -> Option<DocScan> {
        let document = &self.documents[index];
        let parsed = chapter_markup::parse(markup, false)?;
        let body = parsed.body_or_book(document.dtbook)?;
        let dir = parent_dir(&document.path);
        Some(scan_document(&parsed, body, &document.path, |href| {
            resolve_link_key(href, &document.path, dir)
        }))
    }
}

/// Runs `work` for every item, on several archives at once when there are enough of them.
fn for_each_document<T: Send>(
    epub_path: &Path,
    archive: &mut Archive,
    items: &[usize],
    work: impl Fn(&mut Archive, usize) -> T + Sync,
) -> Vec<(usize, T)> {
    let threads = std::thread::available_parallelism()
        .map_or(2, |n| n.get())
        .clamp(2, 4)
        .min(items.len().div_ceil(4));
    let mut others: Vec<Archive> = Vec::new();
    for _ in 1..threads {
        match open_worker_archive(epub_path) {
            Some(other) => others.push(other),
            None => break,
        }
    }
    let next = AtomicUsize::new(0);
    let done = Mutex::new(Vec::with_capacity(items.len()));
    let run = |archive: &mut Archive| {
        while let Some(&item) = items.get(next.fetch_add(1, Ordering::Relaxed)) {
            let result = work(archive, item);
            if let Ok(mut done) = done.lock() {
                done.push((item, result));
            }
        }
    };
    std::thread::scope(|scope| {
        for other in &mut others {
            // Without another thread the others, or this one, do its share.
            let _ = crate::spawn_deep(scope, || run(other));
        }
        run(archive);
    });
    done.into_inner().unwrap_or_default()
}

/// Finds the notes that the documents `wanted` refer to, or those of the whole book.
pub(super) fn build(
    epub_path: &Path,
    archive: &mut Archive,
    dir: &ArchiveDirectory,
    documents: &[SpineDocument],
    wanted: Option<&HashSet<String>>,
    limits: &EpubLimits,
) -> EpubNoteIndex {
    let reader = Reader {
        dir,
        limits,
        documents,
    };
    let order: HashMap<&str, usize> = documents
        .iter()
        .enumerate()
        .rev()
        .map(|(index, document)| (document.path.as_str(), index))
        .collect();
    let mut sources: Vec<usize> = order
        .iter()
        .filter(|(path, _)| wanted.is_none_or(|wanted| wanted.contains(**path)))
        .map(|(_, &index)| index)
        .collect();
    sources.sort_unstable();

    let mut scans: HashMap<usize, DocScan> = HashMap::new();
    let first = for_each_document(epub_path, archive, &sources, |archive, index| {
        let markup = reader.markup(archive, index)?;
        links_to_fragment(&markup)
            .then(|| reader.scan(index, &markup))
            .flatten()
    });
    scans.extend(
        first
            .into_iter()
            .filter_map(|(index, scan)| Some((index, scan?))),
    );
    let sources: Vec<usize> = sources
        .into_iter()
        .filter(|index| scans.contains_key(index))
        .collect();

    let targets: HashSet<usize> = scans
        .values()
        .flat_map(DocScan::target_paths)
        .filter_map(|path| order.get(path).copied())
        .filter(|index| !scans.contains_key(index))
        .collect();
    let mut targets: Vec<usize> = targets.into_iter().collect();
    targets.sort_unstable();
    let second = for_each_document(epub_path, archive, &targets, |archive, index| {
        let markup = reader.markup(archive, index)?;
        reader.scan(index, &markup)
    });
    scans.extend(
        second
            .into_iter()
            .filter_map(|(index, scan)| Some((index, scan?))),
    );

    let place = |index: usize| {
        Some(Place {
            path: documents[index].path.as_str(),
            order: index,
            scan: scans.get(&index)?,
        })
    };
    let mut index = EpubNoteIndex::default();
    for source in sources.into_iter().filter_map(place) {
        let notes = judge_document(source, |path| place(*order.get(path)?));
        for (key, _, note) in notes.iter() {
            let Some((path, id)) = key.split_once('#') else {
                continue;
            };
            if note == NoteUse::Plain {
                continue;
            }
            let Some(span) = order
                .get(path)
                .and_then(|&index| scans.get(&index))
                .and_then(|scan| scan.note_span(id))
            else {
                continue;
            };
            index
                .spans
                .entry(path.to_owned())
                .or_default()
                .insert(id.to_owned(), span);
        }
        if !notes.is_empty() {
            index.documents.insert(source.path.to_owned(), notes);
        }
    }
    index
}

const WIRE_MAGIC: u32 = 0x3149_4E45; // "ENI1" LE

/// The index of the documents `wanted` for a parser outside Rust.
///
/// Both lists are separated by NUL; a DTBook document is marked with a leading `*`.
pub(crate) fn note_index_wire(
    epub_path: &Path,
    documents: &str,
    wanted: Option<&str>,
    limits: &EpubLimits,
) -> Option<Vec<u8>> {
    let (mut archive, dir) = open_archive_with_directory(epub_path, limits).ok()?;
    let documents: Vec<SpineDocument> = documents
        .split('\0')
        .filter(|path| !path.is_empty())
        .map(|path| SpineDocument {
            path: path.strip_prefix('*').unwrap_or(path).to_owned(),
            dtbook: path.starts_with('*'),
        })
        .collect();
    let wanted: Option<HashSet<String>> =
        wanted.map(|paths| paths.split('\0').map(str::to_owned).collect());
    let index = build(
        epub_path,
        &mut archive,
        &dir,
        &documents,
        wanted.as_ref(),
        limits,
    );
    Some(index.encode())
}

fn put_number(out: &mut Vec<u8>, value: usize) {
    out.extend_from_slice(&(value as u32).to_le_bytes());
}

fn put_text(out: &mut Vec<u8>, value: &str) {
    put_number(out, value.len());
    out.extend_from_slice(value.as_bytes());
}

impl EpubNoteIndex {
    fn encode(&self) -> Vec<u8> {
        let mut out = Vec::new();
        out.extend_from_slice(&WIRE_MAGIC.to_le_bytes());
        put_number(
            &mut out,
            self.documents.values().map(|n| n.iter().count()).sum(),
        );
        for (document, notes) in &self.documents {
            for (key, text, note) in notes.iter() {
                put_text(&mut out, document);
                put_text(&mut out, key);
                put_text(&mut out, text);
                put_number(&mut out, note as usize);
            }
        }
        put_number(&mut out, self.spans.values().map(HashMap::len).sum());
        for (document, notes) in &self.spans {
            for (id, span) in notes {
                put_text(&mut out, document);
                put_text(&mut out, id);
                put_number(&mut out, span.skip as usize);
                put_number(&mut out, span.chars as usize);
            }
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_long_run_of_addresses_is_read_once() {
        let started = std::time::Instant::now();
        assert!(!links_to_fragment(&"href=x ".repeat(150_000)));
        assert!(links_to_fragment(&format!(
            "{}<a href='#n'>",
            "href=x ".repeat(1_000)
        )));
        assert!(started.elapsed().as_secs() < 5);
    }

    #[test]
    fn only_links_with_a_fragment_ask_for_a_scan() {
        assert!(links_to_fragment(
            r#"<p><a href="notes.xhtml#n1">1</a></p>"#
        ));
        assert!(links_to_fragment("<a href = '#n1'>1</a>"));
        assert!(links_to_fragment("<a href=#n1>1</a>"));
        assert!(!links_to_fragment(
            r##"<a href="notes.xhtml">1</a> # <b title="#">x</b>"##
        ));
        assert!(!links_to_fragment("<p>no links href"));
    }
}
