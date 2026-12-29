// Common ancestor (merge-base)
pub struct Config {
    pub timeout_ms: u64,
    pub max_retries: u32,
    pub log_level: &'static str,
    pub compression: bool,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            timeout_ms: 10_000,
            max_retries: 5,
            log_level: "debug",
            compression: true,
        }
    }
}

pub fn endpoint_url(host: &str) -> String {
    format!("https://{host}/api/v2")
}

pub fn retry_delay(attempt: u32) -> u64 {
    1u64 << attempt.min(6) * 50
}
