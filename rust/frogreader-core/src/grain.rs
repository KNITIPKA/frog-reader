//! Seamless paper grain for the background of the app.
//!
//! Plain random noise carries detail of every size, and the eye picks out the large part of it as
//! dirty blotches and as a repeating tile. Here only one band is kept: noise softened by a small
//! blur minus the same noise softened by a larger one.

use std::f32::consts::TAU;

/// Middle grey. A pixel above it is lighter than the surface and a pixel below it is darker.
pub const MIDDLE: f32 = 128.0;
/// One standard deviation of the grain, in grey levels. Rare peaks are held at three of them.
pub const DEVIATION: f32 = 32.0;

const MAX_SIZE: usize = 1024;
const MAX_BLUR: f32 = 16.0;

/// `size` x `size` grey pixels whose edges meet. `fine` and `coarse` are the blurs in pixels.
pub fn tile(size: usize, fine: f32, coarse: f32) -> Option<Vec<u8>> {
    let valid =
        (16..=MAX_SIZE).contains(&size) && fine > 0.0 && fine < coarse && coarse <= MAX_BLUR;
    if !valid {
        return None;
    }
    let noise = white_noise(size * size);
    let mut grain = blur(&noise, size, fine);
    for (value, soft) in grain.iter_mut().zip(blur(&noise, size, coarse)) {
        *value -= soft;
    }
    let count = grain.len() as f32;
    let mean = grain.iter().sum::<f32>() / count;
    let spread = (grain.iter().map(|v| (v - mean).powi(2)).sum::<f32>() / count).sqrt();
    if spread <= f32::EPSILON {
        return None;
    }
    let pixel =
        |v: &f32| (MIDDLE + DEVIATION * ((v - mean) / spread).clamp(-3.0, 3.0)).round() as u8;
    Some(grain.iter().map(pixel).collect())
}

/// Always the same numbers, so the background does not change from one start to another.
fn white_noise(count: usize) -> Vec<f32> {
    let mut state = 0x9E37_79B9_7F4A_7C15_u64;
    let mut unit = || {
        state ^= state << 13;
        state ^= state >> 7;
        state ^= state << 17;
        ((state >> 40) as f32 + 0.5) / (1u32 << 24) as f32
    };
    (0..count)
        .map(|_| (-2.0 * unit().ln()).sqrt() * (TAU * unit()).cos())
        .collect()
}

/// Gaussian blur that wraps around the edges.
fn blur(source: &[f32], size: usize, sigma: f32) -> Vec<f32> {
    let reach = (sigma * 3.0).ceil() as usize;
    let mut kernel: Vec<f32> = (0..=2 * reach)
        .map(|i| (-(i as f32 - reach as f32).powi(2) / (2.0 * sigma * sigma)).exp())
        .collect();
    let sum: f32 = kernel.iter().sum();
    kernel.iter_mut().for_each(|weight| *weight /= sum);

    // Enough whole tiles are added for the index to stay positive.
    let shift = size * reach.div_ceil(size) - reach;
    let mut across = vec![0.0; source.len()];
    for (row, out) in source.chunks_exact(size).zip(across.chunks_exact_mut(size)) {
        for (x, value) in out.iter_mut().enumerate() {
            *value = kernel
                .iter()
                .enumerate()
                .map(|(i, weight)| weight * row[(x + shift + i) % size])
                .sum();
        }
    }
    let mut result = vec![0.0; source.len()];
    for (y, out) in result.chunks_exact_mut(size).enumerate() {
        for (i, weight) in kernel.iter().enumerate() {
            let from = (y + shift + i) % size * size;
            for (value, above) in out.iter_mut().zip(&across[from..from + size]) {
                *value += weight * above;
            }
        }
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    const SIZE: usize = 384;

    fn sample() -> Vec<f32> {
        tile(SIZE, 0.74, 1.97)
            .unwrap()
            .into_iter()
            .map(|v| f32::from(v) - MIDDLE)
            .collect()
    }

    fn spread(values: &[f32]) -> f32 {
        (values.iter().map(|v| v * v).sum::<f32>() / values.len() as f32).sqrt()
    }

    #[test]
    fn does_not_shift_the_color_and_is_as_light_as_dark() {
        let grain = sample();
        assert!((grain.iter().sum::<f32>() / grain.len() as f32).abs() < 0.2);
        assert!((spread(&grain) - DEVIATION).abs() < 1.0);
        let lighter = grain.iter().filter(|v| **v > 0.0).count() as f32 / grain.len() as f32;
        assert!((lighter - 0.5).abs() < 0.02, "{lighter}");
    }

    #[test]
    fn has_no_blotches() {
        let grain = sample();
        let block = 32;
        let mut means = Vec::new();
        for by in 0..SIZE / block {
            for bx in 0..SIZE / block {
                let sum: f32 = (0..block)
                    .flat_map(|y| (0..block).map(move |x| (x, y)))
                    .map(|(x, y)| grain[(by * block + y) * SIZE + bx * block + x])
                    .sum();
                means.push(sum / (block * block) as f32);
            }
        }
        // Independent pixels would leave 1.0 here.
        assert!(spread(&means) < 0.6, "{}", spread(&means));
    }

    #[test]
    fn edges_meet() {
        let grain = sample();
        let step = |a: usize, b: usize| {
            let pairs: Vec<f32> = (0..SIZE)
                .flat_map(|i| {
                    [
                        grain[i * SIZE + a] - grain[i * SIZE + b],
                        grain[a * SIZE + i] - grain[b * SIZE + i],
                    ]
                })
                .collect();
            spread(&pairs)
        };
        assert!((step(0, SIZE - 1) - step(100, 101)).abs() < step(100, 101) * 0.2);
    }

    #[test]
    fn refuses_senseless_sizes() {
        assert!(tile(0, 0.7, 2.0).is_none());
        assert!(tile(4096, 0.7, 2.0).is_none());
        assert!(tile(384, 2.0, 2.0).is_none());
        assert!(tile(384, 0.7, f32::NAN).is_none());
        assert!(tile(16, 5.0, 16.0).is_some());
    }
}
