use super::{
    probe_cached_image_dimensions, read_cached_entry_bytes, read_cached_entry_prefix, EntryError,
    EpubZip, OpenError, MAX_ENTRY_BYTES,
};
use std::fs;
use std::io::Write;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use zip::{write::SimpleFileOptions, CompressionMethod, ZipWriter};

struct Scratch(PathBuf);

impl Scratch {
    fn new() -> Self {
        static NEXT: AtomicU64 = AtomicU64::new(0);
        let path = std::env::temp_dir().join(format!(
            "frogreader-epub-zip-{}-{}",
            std::process::id(),
            NEXT.fetch_add(1, Ordering::Relaxed)
        ));
        fs::create_dir(&path).unwrap();
        Self(path)
    }

    fn input(&self, name: &str, bytes: &[u8]) -> PathBuf {
        let path = self.0.join(name);
        fs::write(&path, bytes).unwrap();
        path
    }
}

impl Drop for Scratch {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn streamed_epub() -> Vec<u8> {
    let mut zip = ZipWriter::new_stream(Vec::new());
    let stored = SimpleFileOptions::default().compression_method(CompressionMethod::Stored);
    let deflated = stored.compression_method(CompressionMethod::Deflated);
    zip.start_file("mimetype", stored).unwrap();
    zip.write_all(b"application/epub+zip").unwrap();
    zip.add_directory("OPS/", stored).unwrap();
    zip.start_file("OPS/פרק.xhtml", deflated).unwrap();
    zip.write_all("<p>שלום</p>".as_bytes()).unwrap();
    zip.finish().unwrap().into_inner()
}

#[test]
fn reads_streamed_stored_and_deflated_members_in_central_directory_order() {
    let scratch = Scratch::new();
    let mut zip = EpubZip::open(&scratch.input("streamed.epub", &streamed_epub()), 3, 35).unwrap();
    let mut stored_entry = Vec::from(3u32.to_le_bytes());
    stored_entry.extend_from_slice(&8u32.to_le_bytes());
    stored_entry.extend_from_slice(b"mimetype");
    stored_entry.extend_from_slice(&20u64.to_le_bytes());
    stored_entry.extend_from_slice(&20u64.to_le_bytes());
    stored_entry.push(0);
    assert!(zip.directory.starts_with(&stored_entry));
    assert_eq!(
        zip.read(0).ok().as_deref(),
        Some(&b"application/epub+zip"[..])
    );
    assert!(matches!(zip.read(1), Err(EntryError::Input)));
    assert!(matches!(zip.read(3), Err(EntryError::Input)));

    let output = scratch.input("existing.tmp", b"leftover bytes from an earlier operation");
    assert!(zip.copy(2, &output).is_ok());
    assert_eq!(fs::read(&output).unwrap(), "<p>שלום</p>".as_bytes());
    assert!(matches!(
        zip.copy(2, &scratch.0.join("missing.tmp")),
        Err(EntryError::Output)
    ));
}

#[test]
fn enforces_archive_count_declared_total_and_native_entry_ceiling() {
    let scratch = Scratch::new();
    let mut data = streamed_epub();
    let path = scratch.input("streamed.epub", &data);
    assert!(matches!(
        EpubZip::open(&path, 2, 35),
        Err(OpenError::EntryCount)
    ));
    assert!(matches!(
        EpubZip::open(&path, 3, 34),
        Err(OpenError::DeclaredBytes)
    ));

    // Central directory size at offset 24 in the first member's header.
    let central = data
        .windows(4)
        .position(|bytes| bytes == b"PK\x01\x02")
        .unwrap();
    data[central + 24..central + 28].copy_from_slice(&(MAX_ENTRY_BYTES as u32 + 1).to_le_bytes());
    let path = scratch.input("oversize.epub", &data);
    let mut zip = EpubZip::open(&path, 3, u64::MAX).unwrap();
    assert!(matches!(zip.read(0), Err(EntryError::Input)));
}

#[test]
fn rejects_damaged_members_and_keeps_the_rest_of_the_archive_readable() {
    let scratch = Scratch::new();
    let mut data = streamed_epub();
    let mime = b"application/epub+zip";
    let payload = data
        .windows(mime.len())
        .position(|bytes| bytes == mime)
        .unwrap();
    data[payload] = b'X';
    let mut zip = EpubZip::open(&scratch.input("bad-crc.epub", &data), 3, 35).unwrap();
    assert!(matches!(zip.read(0), Err(EntryError::Input)));
    let output = scratch.input("partial.tmp", b"");
    assert!(matches!(zip.copy(0, &output), Err(EntryError::Input)));
    assert_eq!(zip.read(2).ok().as_deref(), Some("<p>שלום</p>".as_bytes()));
}

#[test]
fn rejects_duplicate_member_names_before_indexing_entries() {
    let scratch = Scratch::new();
    let mut zip = ZipWriter::new_stream(Vec::new());
    zip.start_file("a.xhtml", SimpleFileOptions::default())
        .unwrap();
    zip.start_file("b.xhtml", SimpleFileOptions::default())
        .unwrap();
    let mut data = zip.finish().unwrap().into_inner();
    // Change both local and central names without invalidating header offsets.
    let offsets: Vec<_> = data
        .windows(7)
        .enumerate()
        .filter_map(|(index, bytes)| (bytes == b"b.xhtml").then_some(index))
        .collect();
    assert_eq!(offsets.len(), 2);
    for index in offsets {
        data[index] = b'a';
    }
    let path = scratch.input("duplicate.epub", &data);
    assert!(matches!(
        EpubZip::open(&path, 2, 100),
        Err(OpenError::Archive)
    ));
}

fn minimal_png(width: u32, height: u32) -> Vec<u8> {
    let mut out = vec![0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
    out.extend_from_slice(&13u32.to_be_bytes());
    out.extend_from_slice(b"IHDR");
    out.extend_from_slice(&width.to_be_bytes());
    out.extend_from_slice(&height.to_be_bytes());
    out.extend_from_slice(&[8, 2, 0, 0, 0, 0, 0, 0, 0]);
    out
}

fn minimal_gif(width: u16, height: u16) -> Vec<u8> {
    let mut out = b"GIF89a".to_vec();
    out.extend_from_slice(&width.to_le_bytes());
    out.extend_from_slice(&height.to_le_bytes());
    out.extend_from_slice(&[0, 0, 0]);
    out
}

fn minimal_jpeg(width: u16, height: u16) -> Vec<u8> {
    let mut out = vec![0xFF, 0xD8];
    // APP0 segment (length = 16 -> 14 payload bytes)
    out.extend_from_slice(&[0xFF, 0xE0, 0x00, 0x10]);
    out.extend_from_slice(&[0u8; 14]);
    // SOF0 segment (length = 11 -> precision + height + width + 4 bytes)
    out.extend_from_slice(&[0xFF, 0xC0, 0x00, 0x0B, 0x08]);
    out.extend_from_slice(&height.to_be_bytes());
    out.extend_from_slice(&width.to_be_bytes());
    out.extend_from_slice(&[1, 1, 0x11, 0]);
    // EOI
    out.extend_from_slice(&[0xFF, 0xD9]);
    out
}

fn minimal_webp_vp8x(width: u32, height: u32) -> Vec<u8> {
    let w = width - 1;
    let h = height - 1;
    let mut out = Vec::new();
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&22u32.to_le_bytes());
    out.extend_from_slice(b"WEBP");
    out.extend_from_slice(b"VP8X");
    out.extend_from_slice(&10u32.to_le_bytes());
    out.extend_from_slice(&[0u8; 4]);
    out.extend_from_slice(&[
        (w & 0xFF) as u8,
        ((w >> 8) & 0xFF) as u8,
        ((w >> 16) & 0xFF) as u8,
    ]);
    out.extend_from_slice(&[
        (h & 0xFF) as u8,
        ((h >> 8) & 0xFF) as u8,
        ((h >> 16) & 0xFF) as u8,
    ]);
    out
}

fn minimal_webp_vp8l(width: u32, height: u32) -> Vec<u8> {
    let bits: u32 = ((width - 1) & 0x3FFF) | (((height - 1) & 0x3FFF) << 14);
    let mut out = Vec::new();
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&17u32.to_le_bytes());
    out.extend_from_slice(b"WEBP");
    out.extend_from_slice(b"VP8L");
    out.extend_from_slice(&5u32.to_le_bytes());
    out.push(0x2F);
    out.extend_from_slice(&bits.to_le_bytes());
    out
}

fn minimal_webp_vp8(width: u16, height: u16) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&22u32.to_le_bytes());
    out.extend_from_slice(b"WEBP");
    out.extend_from_slice(b"VP8 ");
    out.extend_from_slice(&10u32.to_le_bytes());
    out.extend_from_slice(&[0x10, 0x00, 0x00]); // keyframe tag (bit 0 == 0)
    out.extend_from_slice(&[0x9D, 0x01, 0x2A]); // VP8 start code
    out.extend_from_slice(&(width & 0x3FFF).to_le_bytes());
    out.extend_from_slice(&(height & 0x3FFF).to_le_bytes());
    out
}

fn jpeg_with_large_exif(width: u16, height: u16, exif_payload_len: usize) -> Vec<u8> {
    let mut out = vec![0xFF, 0xD8];
    let seg_len = (exif_payload_len + 2) as u16;
    out.extend_from_slice(&[0xFF, 0xE1]);
    out.extend_from_slice(&seg_len.to_be_bytes());
    out.resize(out.len() + exif_payload_len, 0x42);
    out.extend_from_slice(&[0xFF, 0xC2, 0x00, 0x0B, 0x08]); // Progressive SOF2
    out.extend_from_slice(&height.to_be_bytes());
    out.extend_from_slice(&width.to_be_bytes());
    out.extend_from_slice(&[1, 1, 0x11, 0]);
    out.extend_from_slice(&[0xFF, 0xD9]);
    out
}

fn minimal_bmp(width: i32, height: i32) -> Vec<u8> {
    let mut out = vec![0u8; 26];
    out[0] = b'B';
    out[1] = b'M';
    out[14..18].copy_from_slice(&40u32.to_le_bytes());
    out[18..22].copy_from_slice(&width.to_le_bytes());
    out[22..26].copy_from_slice(&height.to_le_bytes());
    out
}

#[test]
fn cached_image_reader_reads_bounds_probes_dimensions_and_invalidates_on_replace() {
    let scratch = Scratch::new();
    let png = minimal_png(640, 480);
    let gif = minimal_gif(320, 200);
    let jpg = minimal_jpeg(1024, 768);
    let jpg_exif = jpeg_with_large_exif(1600, 1200, 12 * 1024);
    let webp_x = minimal_webp_vp8x(800, 600);
    let webp_l = minimal_webp_vp8l(512, 256);
    let webp_v = minimal_webp_vp8(640, 360);
    let bmp = minimal_bmp(120, -90);
    let big_svg = format!(
        r#"<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 450">{}</svg>"#,
        "<!--padding-->".repeat(4_000)
    );
    let bomb = vec![0u8; 64 * 1024];

    let mut zip = ZipWriter::new_stream(Vec::new());
    let deflated = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated);
    let stored = SimpleFileOptions::default().compression_method(CompressionMethod::Stored);
    for (name, data, opt) in [
        ("OEBPS/img/pic.png", png.as_slice(), deflated),
        ("OEBPS/img/anim.gif", gif.as_slice(), stored),
        ("OEBPS/img/photo.jpg", jpg.as_slice(), deflated),
        ("OEBPS/img/exif.jpg", jpg_exif.as_slice(), deflated),
        ("OEBPS/img/x.webp", webp_x.as_slice(), deflated),
        ("OEBPS/img/l.webp", webp_l.as_slice(), deflated),
        ("OEBPS/img/v.webp", webp_v.as_slice(), deflated),
        ("OEBPS/img/old.bmp", bmp.as_slice(), deflated),
        ("OEBPS/img/vector.svg", big_svg.as_bytes(), deflated),
        ("OEBPS/img/bomb.bin", bomb.as_slice(), deflated),
    ] {
        zip.start_file(name, opt).unwrap();
        zip.write_all(data).unwrap();
    }
    let bytes = zip.finish().unwrap().into_inner();
    let epub = scratch.input("lazy.epub", &bytes);

    assert_eq!(
        read_cached_entry_bytes(
            &epub,
            "OEBPS/img/pic.png",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some(png.clone())
    );
    // Size ceiling enforced
    assert_eq!(
        read_cached_entry_bytes(&epub, "OEBPS/img/pic.png", 8, 2_000, 8 * 1024 * 1024),
        None
    );
    // Compression ratio check enforced (64 KiB of zeros compresses ~600x)
    assert_eq!(
        read_cached_entry_bytes(&epub, "OEBPS/img/bomb.bin", 1024 * 1024, 10, 1024),
        None
    );
    // Unsafe traversal paths rejected
    assert_eq!(
        read_cached_entry_bytes(&epub, "../evil.png", 1024 * 1024, 2_000, 8 * 1024 * 1024),
        None
    );
    assert_eq!(
        read_cached_entry_bytes(&epub, "/abs.png", 1024 * 1024, 2_000, 8 * 1024 * 1024),
        None
    );

    // Bounded prefix read stops well before full multi-KB SVG payload
    let prefix = read_cached_entry_prefix(
        &epub,
        "OEBPS/img/vector.svg",
        128,
        1024 * 1024,
        2_000,
        8 * 1024 * 1024,
    )
    .unwrap();
    assert_eq!(prefix.len(), 128);
    assert!(std::str::from_utf8(&prefix)
        .unwrap()
        .contains("viewBox=\"0 0 300 450\""));

    // Raster header dimension probing across all supported formats
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/pic.png",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((640, 480))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/anim.gif",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((320, 200))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/photo.jpg",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((1024, 768))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/exif.jpg",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((1600, 1200))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/x.webp",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((800, 600))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/l.webp",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((512, 256))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/v.webp",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((640, 360))
    );
    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/old.bmp",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((120, 90))
    );

    // Replacing the EPUB file invalidates the cached ZipArchive handle
    let png2 = minimal_png(123, 456);
    let mut zip2 = ZipWriter::new_stream(Vec::new());
    zip2.start_file("OEBPS/img/pic.png", stored).unwrap();
    zip2.write_all(&png2).unwrap();
    let bytes2 = zip2.finish().unwrap().into_inner();
    fs::write(&epub, &bytes2).unwrap();

    assert_eq!(
        probe_cached_image_dimensions(
            &epub,
            "OEBPS/img/pic.png",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some((123, 456))
    );
    assert_eq!(
        read_cached_entry_bytes(
            &epub,
            "OEBPS/img/pic.png",
            1024 * 1024,
            2_000,
            8 * 1024 * 1024
        ),
        Some(png2)
    );
}

#[cfg(unix)]
#[test]
fn a_borrowed_descriptor_is_read_in_place_and_left_open() {
    use std::io::Read;
    use std::os::fd::AsRawFd;

    let scratch = Scratch::new();
    let path = scratch.input("book.epub", &streamed_epub());
    let mut picked = fs::File::open(&path).unwrap();
    let file = super::duplicate(picked.as_raw_fd()).unwrap();
    let mut archive = EpubZip::from_file(file, 10, 1_000_000).ok().unwrap();
    assert_eq!(archive.read(0).ok().unwrap(), b"application/epub+zip");
    drop(archive);

    let mut byte = [0; 1];
    use std::io::Seek;
    picked.rewind().unwrap();
    assert_eq!(picked.read(&mut byte).unwrap(), 1);
}
