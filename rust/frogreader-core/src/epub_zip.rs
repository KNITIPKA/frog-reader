use crate::call_jni;
use crate::epub_package::epub_frb::is_safe_archive_path;
use jni::objects::{JByteArray, JObject, JString};
use jni::sys::{jbyteArray, jint, jlong};
use jni::JNIEnv;
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{BufReader, Read, Write};
use std::path::Path;
use std::ptr;
use std::sync::{Arc, Mutex, OnceLock};
use std::time::UNIX_EPOCH;
use zip::ZipArchive;

#[cfg(test)]
mod tests;

const MAX_ENTRY_BYTES: u64 = 64 * 1024 * 1024;
const MAX_DIRECTORY_BYTES: usize = 16 * 1024 * 1024;
const MAX_SESSIONS: usize = 32;
const MAX_CACHED_IMAGE_ARCHIVES: usize = 4;
const MAX_LAZY_ARCHIVE_ENTRIES: usize = 20_000;
const MAX_PREFIX_READ_BYTES: usize = 256 * 1024;
const MAX_JPEG_PROBE_BYTES: usize = 256 * 1024;

struct EpubZip {
    archive: ZipArchive<BufReader<File>>,
    directory: Vec<u8>,
}

#[derive(Debug)]
enum OpenError {
    Archive,
    EntryCount,
    DeclaredBytes,
}

enum EntryError {
    Input,
    Output,
}

impl EpubZip {
    fn open(path: &Path, max_entries: usize, max_declared: u64) -> Result<Self, OpenError> {
        let file = File::open(path).map_err(|_| OpenError::Archive)?;
        Self::from_file(file, max_entries, max_declared)
    }

    fn from_file(file: File, max_entries: usize, max_declared: u64) -> Result<Self, OpenError> {
        let archive = ZipArchive::new(BufReader::new(file)).map_err(|_| OpenError::Archive)?;
        if archive.len() > max_entries {
            return Err(OpenError::EntryCount);
        }
        // Ambiguous names would hide entries from the decoded directory and its budgets.
        if archive.has_duplicate_names() {
            return Err(OpenError::Archive);
        }
        let mut directory = Vec::new();
        directory.extend_from_slice(&(archive.len() as u32).to_le_bytes());
        let mut names = std::collections::HashSet::with_capacity(archive.len());
        let mut declared = 0u64;
        for index in 0..archive.len() {
            let entry = archive
                .by_index_data(index)
                .map_err(|_| OpenError::Archive)?;
            let name = entry.name().map_err(|_| OpenError::Archive)?;
            let size = entry.size();
            let compressed = entry.compressed_size();
            declared = declared.checked_add(size).ok_or(OpenError::DeclaredBytes)?;
            if declared > max_declared {
                return Err(OpenError::DeclaredBytes);
            }
            if name.is_empty()
                || compressed > i64::MAX as u64
                || name.len() + 21 > MAX_DIRECTORY_BYTES - directory.len()
                || !names.insert(name.to_string())
            {
                return Err(OpenError::Archive);
            }
            directory.extend_from_slice(&(name.len() as u32).to_le_bytes());
            directory.extend_from_slice(name.as_bytes());
            directory.extend_from_slice(&size.to_le_bytes());
            directory.extend_from_slice(&compressed.to_le_bytes());
            directory.push(u8::from(name.ends_with('/')));
        }
        Ok(Self { archive, directory })
    }

    fn read(&mut self, index: usize) -> Result<Vec<u8>, EntryError> {
        let size = self.entry_size(index)?;
        let mut output = Vec::new();
        output
            .try_reserve_exact(size as usize)
            .map_err(|_| EntryError::Input)?;
        self.extract(index, size, &mut output)?;
        Ok(output)
    }

    fn copy(&mut self, index: usize, target: &Path) -> Result<(), EntryError> {
        let size = self.entry_size(index)?;
        let mut file = OpenOptions::new()
            .write(true)
            .truncate(true)
            .open(target)
            .map_err(|_| EntryError::Output)?;
        self.extract(index, size, &mut file)
    }

    fn entry_size(&self, index: usize) -> Result<u64, EntryError> {
        let entry = self
            .archive
            .by_index_data(index)
            .map_err(|_| EntryError::Input)?;
        let size = entry.size();
        if size > MAX_ENTRY_BYTES || entry.is_dir() {
            return Err(EntryError::Input);
        }
        Ok(size)
    }

    fn extract(
        &mut self,
        index: usize,
        expected: u64,
        output: &mut impl Write,
    ) -> Result<(), EntryError> {
        let mut entry = self
            .archive
            .by_index(index)
            .map_err(|_| EntryError::Input)?;
        let mut buffer = [0; 16 * 1024];
        let mut written = 0u64;
        loop {
            let count = entry.read(&mut buffer).map_err(|_| EntryError::Input)?;
            if count == 0 {
                break;
            }
            if count as u64 > expected - written {
                return Err(EntryError::Input);
            }
            output
                .write_all(&buffer[..count])
                .map_err(|_| EntryError::Output)?;
            written += count as u64;
        }
        // ZipFile validates CRC at EOF; it does not reject a short decoded entry.
        if written != expected {
            return Err(EntryError::Input);
        }
        Ok(())
    }
}

type ArchiveHandle = Arc<Mutex<EpubZip>>;

#[derive(Default)]
struct Sessions {
    last: i64,
    live: HashMap<i64, ArchiveHandle>,
}

fn sessions() -> &'static Mutex<Sessions> {
    static SESSIONS: OnceLock<Mutex<Sessions>> = OnceLock::new();
    SESSIONS.get_or_init(Mutex::default)
}

fn with_archive<T>(handle: jlong, use_archive: impl FnOnce(&mut EpubZip) -> T) -> Option<T> {
    let archive = sessions().lock().ok()?.live.get(&handle)?.clone();
    let mut archive = archive.lock().ok()?;
    Some(use_archive(&mut archive))
}

pub(crate) fn read_entry_bytes(handle: jlong, index: usize) -> Option<Vec<u8>> {
    with_archive(handle, |archive| archive.read(index).ok()).flatten()
}

#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustEpubZipNative_open(
    mut env: JNIEnv,
    _receiver: JObject,
    path: JString,
    max_entries: jint,
    max_declared: jlong,
) -> jlong {
    call_jni(&mut env, 0, |env| {
        if max_entries <= 0 || max_declared < 0 {
            return Ok(0);
        }
        let path: String = env.get_string(&path).map_err(|e| e.to_string())?.into();
        Ok(register(EpubZip::open(
            Path::new(&path),
            max_entries as usize,
            max_declared as u64,
        )))
    })
}

/// Reads a picked file in place. The descriptor stays with the caller: the archive keeps its own copy.
#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustEpubZipNative_openFd(
    mut env: JNIEnv,
    _receiver: JObject,
    fd: jint,
    max_entries: jint,
    max_declared: jlong,
) -> jlong {
    call_jni(&mut env, 0, |_| {
        if fd < 0 || max_entries <= 0 || max_declared < 0 {
            return Ok(0);
        }
        let Some(file) = duplicate(fd) else {
            return Ok(0);
        };
        Ok(register(EpubZip::from_file(
            file,
            max_entries as usize,
            max_declared as u64,
        )))
    })
}

#[cfg(unix)]
fn duplicate(fd: jint) -> Option<File> {
    use std::os::fd::BorrowedFd;
    // SAFETY: the caller holds the descriptor open for the whole call, and only a duplicate is kept.
    let borrowed = unsafe { BorrowedFd::borrow_raw(fd) };
    borrowed.try_clone_to_owned().ok().map(File::from)
}

#[cfg(not(unix))]
fn duplicate(_fd: jint) -> Option<File> {
    None
}

/// The handle of an opened archive, or the code of the limit it broke.
fn register(opened: Result<EpubZip, OpenError>) -> jlong {
    let archive = match opened {
        Ok(archive) => archive,
        Err(OpenError::EntryCount) => return -1,
        Err(OpenError::DeclaredBytes) => return -2,
        Err(OpenError::Archive) => return 0,
    };
    let Ok(mut sessions) = sessions().lock() else {
        return 0;
    };
    if sessions.live.len() == MAX_SESSIONS || sessions.last == i64::MAX {
        return 0;
    }
    sessions.last += 1;
    let handle = sessions.last;
    sessions.live.insert(handle, Arc::new(Mutex::new(archive)));
    handle
}

#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustEpubZipNative_directory(
    mut env: JNIEnv,
    _receiver: JObject,
    handle: jlong,
) -> jbyteArray {
    call_jni(&mut env, ptr::null_mut(), |env| {
        with_archive(handle, |archive| {
            env.byte_array_from_slice(&archive.directory)
                .map(JByteArray::into_raw)
                .map_err(|e| e.to_string())
        })
        .unwrap_or(Ok(ptr::null_mut()))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustEpubZipNative_read(
    mut env: JNIEnv,
    _receiver: JObject,
    handle: jlong,
    index: jint,
) -> jbyteArray {
    call_jni(&mut env, ptr::null_mut(), |env| {
        if index < 0 {
            return Ok(ptr::null_mut());
        }
        let Some(Ok(bytes)) = with_archive(handle, |archive| archive.read(index as usize)) else {
            return Ok(ptr::null_mut());
        };
        env.byte_array_from_slice(&bytes)
            .map(JByteArray::into_raw)
            .map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustEpubZipNative_copy(
    mut env: JNIEnv,
    _receiver: JObject,
    handle: jlong,
    index: jint,
    path: JString,
) -> jint {
    call_jni(&mut env, 1, |env| {
        if index < 0 {
            return Ok(1);
        }
        let path: String = env.get_string(&path).map_err(|e| e.to_string())?.into();
        Ok(
            match with_archive(handle, |archive| {
                archive.copy(index as usize, Path::new(&path))
            }) {
                Some(Ok(())) => 0,
                Some(Err(EntryError::Output)) => 2,
                _ => 1,
            },
        )
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustEpubZipNative_close(
    mut env: JNIEnv,
    _receiver: JObject,
    handle: jlong,
) {
    call_jni(&mut env, (), |_| {
        if let Ok(mut sessions) = sessions().lock() {
            sessions.live.remove(&handle);
        }
        Ok(())
    });
}

// --------------------------------------------------------------------------- Lazy Image Reader

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
struct FileFingerprint {
    len: u64,
    modified_ns: Option<u128>,
    #[cfg(unix)]
    dev: u64,
    #[cfg(unix)]
    ino: u64,
}

impl FileFingerprint {
    fn from_path(path: &Path) -> Option<Self> {
        let meta = fs::metadata(path).ok()?;
        if !meta.is_file() {
            return None;
        }
        let modified_ns = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_nanos());
        #[cfg(unix)]
        let (dev, ino) = {
            use std::os::unix::fs::MetadataExt;
            (meta.dev(), meta.ino())
        };
        Some(Self {
            len: meta.len(),
            modified_ns,
            #[cfg(unix)]
            dev,
            #[cfg(unix)]
            ino,
        })
    }
}

#[derive(Clone, Copy, Debug)]
struct CachedZipEntry {
    index: usize,
    size: u64,
    compressed: u64,
    is_dir: bool,
}

struct CachedImageArchive {
    archive: ZipArchive<BufReader<File>>,
    by_name: HashMap<String, CachedZipEntry>,
}

impl CachedImageArchive {
    fn open(path: &Path) -> Option<Self> {
        let file = File::open(path).ok()?;
        let archive = ZipArchive::new(BufReader::new(file)).ok()?;
        if archive.len() > MAX_LAZY_ARCHIVE_ENTRIES || archive.has_duplicate_names() {
            return None;
        }
        let mut by_name = HashMap::with_capacity(archive.len());
        for index in 0..archive.len() {
            let entry = archive.by_index_data(index).ok()?;
            let name = entry.name().ok()?;
            if name.is_empty() {
                continue;
            }
            let size = entry.size();
            let compressed = entry.compressed_size();
            let is_dir = name.ends_with('/') || entry.is_dir();
            by_name.insert(
                name.into_owned(),
                CachedZipEntry {
                    index,
                    size,
                    compressed,
                    is_dir,
                },
            );
        }
        Some(Self { archive, by_name })
    }

    fn validated_entry(
        &self,
        entry_path: &str,
        max_entry_bytes: u64,
        max_compression_ratio: u64,
        compression_ratio_check_from_bytes: u64,
    ) -> Option<CachedZipEntry> {
        if !is_safe_archive_path(entry_path) || entry_path.ends_with('/') {
            return None;
        }
        let entry = *self.by_name.get(entry_path)?;
        if entry.is_dir {
            return None;
        }
        let effective_max = max_entry_bytes.min(MAX_ENTRY_BYTES);
        if entry.size > effective_max {
            return None;
        }
        if entry.size >= compression_ratio_check_from_bytes
            && entry.size
                > entry
                    .compressed
                    .max(1)
                    .saturating_mul(max_compression_ratio)
        {
            return None;
        }
        Some(entry)
    }

    fn read_exact(
        &mut self,
        entry_path: &str,
        max_entry_bytes: u64,
        max_compression_ratio: u64,
        compression_ratio_check_from_bytes: u64,
    ) -> Option<Vec<u8>> {
        let entry = self.validated_entry(
            entry_path,
            max_entry_bytes,
            max_compression_ratio,
            compression_ratio_check_from_bytes,
        )?;
        let mut out = Vec::new();
        out.try_reserve_exact(usize::try_from(entry.size).ok()?)
            .ok()?;
        let mut reader = self.archive.by_index(entry.index).ok()?;
        let mut buffer = [0_u8; 16 * 1024];
        let mut written = 0_u64;
        loop {
            let count = reader.read(&mut buffer).ok()?;
            if count == 0 {
                break;
            }
            if (count as u64) > entry.size - written {
                return None;
            }
            out.extend_from_slice(&buffer[..count]);
            written += count as u64;
        }
        if written != entry.size {
            return None;
        }
        Some(out)
    }

    fn read_prefix(
        &mut self,
        entry_path: &str,
        max_prefix_bytes: usize,
        max_entry_bytes: u64,
        max_compression_ratio: u64,
        compression_ratio_check_from_bytes: u64,
    ) -> Option<Vec<u8>> {
        let entry = self.validated_entry(
            entry_path,
            max_entry_bytes,
            max_compression_ratio,
            compression_ratio_check_from_bytes,
        )?;
        let limit = max_prefix_bytes
            .min(MAX_PREFIX_READ_BYTES)
            .min(usize::try_from(entry.size).unwrap_or(MAX_PREFIX_READ_BYTES));
        let mut out = Vec::new();
        out.try_reserve_exact(limit).ok()?;
        let mut reader = self.archive.by_index(entry.index).ok()?;
        let mut buffer = [0_u8; 8 * 1024];
        while out.len() < limit {
            let remaining = limit - out.len();
            let to_read = remaining.min(buffer.len());
            let count = reader.read(&mut buffer[..to_read]).ok()?;
            if count == 0 {
                break;
            }
            out.extend_from_slice(&buffer[..count]);
        }
        Some(out)
    }

    fn probe_raster_dimensions(
        &mut self,
        entry_path: &str,
        max_entry_bytes: u64,
        max_compression_ratio: u64,
        compression_ratio_check_from_bytes: u64,
    ) -> Option<(u32, u32)> {
        let entry = self.validated_entry(
            entry_path,
            max_entry_bytes,
            max_compression_ratio,
            compression_ratio_check_from_bytes,
        )?;
        let reader = self.archive.by_index(entry.index).ok()?;
        let max_scan = usize::try_from(entry.size)
            .unwrap_or(MAX_JPEG_PROBE_BYTES)
            .min(MAX_JPEG_PROBE_BYTES);
        probe_image_dimensions_from_reader(reader, max_scan)
    }
}

struct CachedArchiveSlot {
    fingerprint: FileFingerprint,
    last_used: u64,
    archive: Arc<Mutex<CachedImageArchive>>,
}

#[derive(Default)]
struct ImageArchiveCache {
    tick: u64,
    slots: HashMap<String, CachedArchiveSlot>,
}

fn image_archive_cache() -> &'static Mutex<ImageArchiveCache> {
    static CACHE: OnceLock<Mutex<ImageArchiveCache>> = OnceLock::new();
    CACHE.get_or_init(Mutex::default)
}

fn cached_image_archive(epub_path: &Path) -> Option<Arc<Mutex<CachedImageArchive>>> {
    let key = epub_path.to_str()?;
    let Some(fingerprint) = FileFingerprint::from_path(epub_path) else {
        if let Ok(mut cache) = image_archive_cache().lock() {
            cache.slots.remove(key);
        }
        return None;
    };

    {
        let mut cache = image_archive_cache().lock().ok()?;
        if let Some(existing) = cache.slots.get(key) {
            if existing.fingerprint == fingerprint {
                cache.tick = cache.tick.saturating_add(1);
                let tick = cache.tick;
                if let Some(slot) = cache.slots.get_mut(key) {
                    slot.last_used = tick;
                    return Some(slot.archive.clone());
                }
            } else {
                cache.slots.remove(key);
            }
        }
    }

    let opened = Arc::new(Mutex::new(CachedImageArchive::open(epub_path)?));
    let mut cache = image_archive_cache().lock().ok()?;
    if cache.slots.len() >= MAX_CACHED_IMAGE_ARCHIVES && !cache.slots.contains_key(key) {
        if let Some(oldest_key) = cache
            .slots
            .iter()
            .min_by_key(|(_, slot)| slot.last_used)
            .map(|(k, _)| k.clone())
        {
            cache.slots.remove(&oldest_key);
        }
    }
    cache.tick = cache.tick.saturating_add(1);
    let tick = cache.tick;
    cache.slots.insert(
        key.to_owned(),
        CachedArchiveSlot {
            fingerprint,
            last_used: tick,
            archive: opened.clone(),
        },
    );
    Some(opened)
}

pub(crate) fn read_cached_entry_bytes(
    epub_path: &Path,
    entry_path: &str,
    max_entry_bytes: u64,
    max_compression_ratio: u64,
    compression_ratio_check_from_bytes: u64,
) -> Option<Vec<u8>> {
    if max_entry_bytes == 0 || max_compression_ratio == 0 {
        return None;
    }
    let archive = cached_image_archive(epub_path)?;
    let mut guard = archive.lock().ok()?;
    guard.read_exact(
        entry_path,
        max_entry_bytes,
        max_compression_ratio,
        compression_ratio_check_from_bytes,
    )
}

pub(crate) fn read_cached_entry_prefix(
    epub_path: &Path,
    entry_path: &str,
    max_prefix_bytes: usize,
    max_entry_bytes: u64,
    max_compression_ratio: u64,
    compression_ratio_check_from_bytes: u64,
) -> Option<Vec<u8>> {
    if max_prefix_bytes == 0 || max_entry_bytes == 0 || max_compression_ratio == 0 {
        return None;
    }
    let archive = cached_image_archive(epub_path)?;
    let mut guard = archive.lock().ok()?;
    guard.read_prefix(
        entry_path,
        max_prefix_bytes,
        max_entry_bytes,
        max_compression_ratio,
        compression_ratio_check_from_bytes,
    )
}

pub(crate) fn probe_cached_image_dimensions(
    epub_path: &Path,
    entry_path: &str,
    max_entry_bytes: u64,
    max_compression_ratio: u64,
    compression_ratio_check_from_bytes: u64,
) -> Option<(u32, u32)> {
    if max_entry_bytes == 0 || max_compression_ratio == 0 {
        return None;
    }
    let archive = cached_image_archive(epub_path)?;
    let mut guard = archive.lock().ok()?;
    guard.probe_raster_dimensions(
        entry_path,
        max_entry_bytes,
        max_compression_ratio,
        compression_ratio_check_from_bytes,
    )
}

fn read_up_to<R: Read>(reader: &mut R, buf: &mut [u8]) -> usize {
    let mut total = 0;
    while total < buf.len() {
        match reader.read(&mut buf[total..]) {
            Ok(0) => break,
            Ok(n) => total += n,
            Err(_) => break,
        }
    }
    total
}

fn valid_dims(w: u32, h: u32) -> Option<(u32, u32)> {
    (w > 0 && h > 0 && w <= 1_000_000 && h <= 1_000_000).then_some((w, h))
}

fn probe_image_dimensions_from_reader<R: Read>(
    mut reader: R,
    max_scan: usize,
) -> Option<(u32, u32)> {
    let mut head = [0_u8; 32];
    let n = read_up_to(&mut reader, &mut head[..max_scan.min(32)]);
    if n < 2 {
        return None;
    }
    // PNG: 8-byte signature + 4-byte len + "IHDR" + u32 BE width + u32 BE height
    if n >= 24
        && head[..8] == [0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]
        && &head[12..16] == b"IHDR"
    {
        let w = u32::from_be_bytes([head[16], head[17], head[18], head[19]]);
        let h = u32::from_be_bytes([head[20], head[21], head[22], head[23]]);
        return valid_dims(w, h);
    }
    // GIF: "GIF87a" / "GIF89a" + u16 LE width + u16 LE height
    if n >= 10 && (&head[..6] == b"GIF87a" || &head[..6] == b"GIF89a") {
        let w = u16::from_le_bytes([head[6], head[7]]) as u32;
        let h = u16::from_le_bytes([head[8], head[9]]) as u32;
        return valid_dims(w, h);
    }
    // WebP: "RIFF" + size + "WEBP" + ("VP8X" | "VP8 " | "VP8L")
    if n >= 25 && &head[..4] == b"RIFF" && &head[8..12] == b"WEBP" {
        match &head[12..16] {
            b"VP8X" if n >= 30 => {
                let w = 1
                    + (u32::from(head[24])
                        | (u32::from(head[25]) << 8)
                        | (u32::from(head[26]) << 16));
                let h = 1
                    + (u32::from(head[27])
                        | (u32::from(head[28]) << 8)
                        | (u32::from(head[29]) << 16));
                return valid_dims(w, h);
            }
            b"VP8 " if n >= 30 && (head[20] & 1) == 0 && head[23..26] == [0x9D, 0x01, 0x2A] => {
                let w = (u16::from_le_bytes([head[26], head[27]]) & 0x3FFF) as u32;
                let h = (u16::from_le_bytes([head[28], head[29]]) & 0x3FFF) as u32;
                return valid_dims(w, h);
            }
            b"VP8L" if n >= 25 && head[20] == 0x2F => {
                let bits = u32::from_le_bytes([head[21], head[22], head[23], head[24]]);
                let w = (bits & 0x3FFF) + 1;
                let h = ((bits >> 14) & 0x3FFF) + 1;
                return valid_dims(w, h);
            }
            _ => return None,
        }
    }
    // BMP: "BM" + DIB header
    if n >= 26 && &head[..2] == b"BM" {
        let dib_size = u32::from_le_bytes([head[14], head[15], head[16], head[17]]);
        if dib_size == 12 {
            let w = u16::from_le_bytes([head[18], head[19]]) as u32;
            let h = u16::from_le_bytes([head[20], head[21]]) as u32;
            return valid_dims(w, h);
        } else if dib_size >= 40 {
            let w = i32::from_le_bytes([head[18], head[19], head[20], head[21]]).unsigned_abs();
            let h = i32::from_le_bytes([head[22], head[23], head[24], head[25]]).unsigned_abs();
            return valid_dims(w, h);
        }
        return None;
    }
    // JPEG: SOI (FF D8) followed by marker segments until SOF0..SOF15
    if head[0] == 0xFF && head[1] == 0xD8 {
        return probe_jpeg_dimensions(&head[2..n], reader, max_scan.saturating_sub(2));
    }
    None
}

fn probe_jpeg_dimensions<R: Read>(
    initial: &[u8],
    mut reader: R,
    max_bytes: usize,
) -> Option<(u32, u32)> {
    let mut consumed = 0usize;
    let mut initial_pos = 0usize;
    let mut chunk = [0_u8; 4096];
    let mut chunk_pos = 0usize;
    let mut chunk_len = 0usize;
    let mut next_byte = || -> Option<u8> {
        if consumed >= max_bytes {
            return None;
        }
        if initial_pos < initial.len() {
            let b = initial[initial_pos];
            initial_pos += 1;
            consumed += 1;
            return Some(b);
        }
        if chunk_pos >= chunk_len {
            let remaining = max_bytes - consumed;
            let to_read = remaining.min(chunk.len());
            match reader.read(&mut chunk[..to_read]) {
                Ok(0) | Err(_) => return None,
                Ok(n) => {
                    chunk_pos = 0;
                    chunk_len = n;
                }
            }
        }
        let b = chunk[chunk_pos];
        chunk_pos += 1;
        consumed += 1;
        Some(b)
    };
    let skip_bytes = |mut count: usize, next_b: &mut dyn FnMut() -> Option<u8>| -> bool {
        while count > 0 {
            if next_b().is_none() {
                return false;
            }
            count -= 1;
        }
        true
    };

    loop {
        let mut b = next_byte()?;
        while b != 0xFF {
            b = next_byte()?;
        }
        while b == 0xFF {
            b = next_byte()?;
        }
        let marker = b;
        match marker {
            // Stuffed byte outside entropy-coded data is invalid here
            0x00 => return None,
            // Standalone markers without a length field
            0x01 | 0xD0..=0xD8 => continue,
            // EOI or SOS (image scan data begins)
            0xD9 | 0xDA => return None,
            // Start of Frame markers (baseline, extended, progressive, lossless, etc.)
            0xC0..=0xC3 | 0xC5..=0xC7 | 0xC9..=0xCB | 0xCD..=0xCF => {
                let len_hi = next_byte()?;
                let len_lo = next_byte()?;
                let seg_len = u16::from_be_bytes([len_hi, len_lo]) as usize;
                if seg_len < 7 {
                    return None;
                }
                let _precision = next_byte()?;
                let h = u16::from_be_bytes([next_byte()?, next_byte()?]) as u32;
                let w = u16::from_be_bytes([next_byte()?, next_byte()?]) as u32;
                return valid_dims(w, h);
            }
            _ => {
                let len_hi = next_byte()?;
                let len_lo = next_byte()?;
                let seg_len = u16::from_be_bytes([len_hi, len_lo]) as usize;
                if seg_len < 2 {
                    return None;
                }
                if !skip_bytes(seg_len - 2, &mut next_byte) {
                    return None;
                }
            }
        }
    }
}
