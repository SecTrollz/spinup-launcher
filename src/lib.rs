#![forbid(unsafe_code)]
pub mod auth;
pub mod config;
pub mod container;
pub mod ipc;
pub mod run;
pub mod sim;

pub type Result<T> = std::result::Result<T, String>;

/// 16 or 32 random bytes from the OS.
pub fn random<const N: usize>() -> Result<[u8; N]> {
    use ring::rand::SecureRandom;
    let mut b = [0u8; N];
    ring::rand::SystemRandom::new()
        .fill(&mut b)
        .map_err(|_| "system random source failed".to_string())?;
    Ok(b)
}

pub fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}

pub fn now() -> Result<u64> {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .map_err(|_| "system clock is before 1970".to_string())
}
