// Common ancestor (merge-base)
pub struct Config {
    pub timeout_ms: u64,
    pub max_retries: u32,
    pub log_level: &'static str,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            timeout_ms: 5_000,
            max_retries: 3,
            log_level: "info",
        }
    }
}

pub fn endpoint_url(host: &str) -> String {
    format!("http://{host}/api/v1")
}

pub fn retry_delay(attempt: u32) -> u64 {
    attempt as u64 * 100
}
