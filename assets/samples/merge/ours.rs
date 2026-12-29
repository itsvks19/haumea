// Common ancestor (merge-base)
// Added by HEAD: HTTP/2 pooling support
pub struct Config {
    pub timeout_ms: u64,
    pub max_retries: u32,
    pub log_level: &'static str,
    pub enable_http2: bool,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            timeout_ms: 8_000,
            max_retries: 5,
            log_level: "info",
            enable_http2: true,
        }
    }
}

pub fn endpoint_url(host: &str) -> String {
    format!("https://{host}/api/v2")
}

pub fn retry_delay(attempt: u32) -> u64 {
    (attempt as u64 * 150).min(2_000)
}
