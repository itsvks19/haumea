use crop::{Rope, RopeBuilder};
use regex::{Regex, RegexBuilder};

#[inline]
fn is_word_char(c: char) -> bool {
    c.is_alphanumeric() || c == '_'
}

#[inline]
fn whole_word_ok(text: &str, start: usize, end: usize) -> bool {
    let left_ok = start == 0 || text[..start].chars().next_back().is_none_or(|c| !is_word_char(c));
    let right_ok = end >= text.len() || text[end..].chars().next().is_none_or(|c| !is_word_char(c));
    left_ok && right_ok
}

/// Single search match with UTF-16 document offsets and 0-based line/column positions.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(C)]
pub struct SearchMatch {
    pub start_utf16: i32,
    pub end_utf16: i32,
    pub start_line: i32,
    pub start_col_utf16: i32,
    pub end_line: i32,
    pub end_col_utf16: i32,
}

const _: () = {
    assert!(size_of::<SearchMatch>() == 6 * size_of::<i32>());
    assert!(align_of::<SearchMatch>() == align_of::<i32>());
};

#[inline]
pub fn matches_as_i32(matches: &[SearchMatch]) -> &[i32] {
    unsafe { std::slice::from_raw_parts(matches.as_ptr().cast::<i32>(), matches.len() * 6) }
}

struct LineMatchCtx<'a> {
    body: &'a str,
    whole_word: bool,
    is_ascii: bool,
    line_idx: usize,
    line_u16_start: usize,
    previous_byte_end: usize,
    previous_utf16_end: usize,
    max_matches: usize,
}

impl<'a> LineMatchCtx<'a> {
    #[inline]
    fn push_match(&mut self, match_start_byte: usize, match_end_byte: usize, out: &mut Vec<SearchMatch>) -> bool {
        if match_end_byte <= match_start_byte {
            return false;
        }
        if self.whole_word && !whole_word_ok(self.body, match_start_byte, match_end_byte) {
            return false;
        }

        let (start_column_utf16, end_column_utf16) = if self.is_ascii {
            (match_start_byte, match_end_byte)
        } else {
            let start_utf16 = self.previous_utf16_end + self.body[self.previous_byte_end..match_start_byte].encode_utf16().count();
            let end_utf16 = start_utf16 + self.body[match_start_byte..match_end_byte].encode_utf16().count();
            self.previous_byte_end = match_end_byte;
            self.previous_utf16_end = end_utf16;
            (start_utf16, end_utf16)
        };
        out.push(SearchMatch {
            start_utf16: (self.line_u16_start + start_column_utf16) as i32,
            end_utf16: (self.line_u16_start + end_column_utf16) as i32,
            start_line: self.line_idx as i32,
            start_col_utf16: start_column_utf16 as i32,
            end_line: self.line_idx as i32,
            end_col_utf16: end_column_utf16 as i32,
        });
        out.len() >= self.max_matches
    }
}

/// Scans a `crop::Rope` directly in a single sequential `rope.chunks()` pass with running
/// line/UTF-16 offsets. Exact case-sensitive literals bypass the regex engine entirely.
pub fn find_all(
    rope: &Rope,
    query: &str,
    match_case: bool,
    whole_word: bool,
    use_regex: bool,
    max_matches: usize,
) -> Result<Vec<SearchMatch>, String> {
    if query.is_empty() || rope.byte_len() == 0 || max_matches == 0 {
        return Ok(Vec::new());
    }

    let is_fast_literal = !use_regex && match_case && !query.contains('\n');
    let regex = if is_fast_literal {
        None
    } else {
        let pattern = if use_regex { query.to_string() } else { regex::escape(query) };
        Some(
            RegexBuilder::new(&pattern)
                .case_insensitive(!match_case)
                .build()
                .map_err(|e| e.to_string().lines().next().unwrap_or("Invalid regex").to_string())?,
        )
    };

    // only materialize a contiguous buffer when a regex can span across line breaks
    let needs_full_text = use_regex
        && (query.contains("\\n")
            || query.contains('\n')
            || query.contains("\\r")
            || query.contains("\\s")
            || query.contains("(?s")
            || query.contains("(?m"));

    let mut matches = Vec::with_capacity(64.min(max_matches));
    if needs_full_text {
        let regex = regex.as_ref().expect("regex compiled for multiline query");
        let full_text = rope.to_string();
        for m in regex.find_iter(&full_text) {
            let match_start_byte = m.start();
            let match_end_byte = m.end();

            if match_end_byte <= match_start_byte {
                continue;
            }

            if whole_word && !whole_word_ok(&full_text, match_start_byte, match_end_byte) {
                continue;
            }

            let start_line = rope.line_of_byte(match_start_byte);
            let end_line = rope.line_of_byte(match_end_byte.saturating_sub(1));
            let start_line_byte = rope.byte_of_line(start_line);
            let end_line_byte = rope.byte_of_line(end_line);
            let start_utf16 = rope.utf16_code_unit_of_byte(match_start_byte);
            let end_utf16 = rope.utf16_code_unit_of_byte(match_end_byte);
            let start_column_utf16 = start_utf16 - rope.utf16_code_unit_of_byte(start_line_byte);
            let end_column_utf16 = end_utf16 - rope.utf16_code_unit_of_byte(end_line_byte);

            matches.push(SearchMatch {
                start_utf16: start_utf16 as i32,
                end_utf16: end_utf16 as i32,
                start_line: start_line as i32,
                start_col_utf16: start_column_utf16 as i32,
                end_line: end_line as i32,
                end_col_utf16: end_column_utf16 as i32,
            });

            if matches.len() >= max_matches {
                break;
            }
        }
        return Ok(matches);
    }

    let mut line_buf = String::with_capacity(128);
    let mut line_idx = 0usize;
    let mut line_u16_start = 0usize;

    let query_len = query.len();
    let first_query_byte = query.as_bytes()[0];
    let regex_ref = regex.as_ref();

    let scan_line = |raw_line: &str, line_idx: usize, line_u16_start: usize, out: &mut Vec<SearchMatch>| -> (usize, bool) {
        let line_text = raw_line.strip_suffix('\r').unwrap_or(raw_line);
        let raw_u16 = if raw_line.is_ascii() { raw_line.len() } else { raw_line.encode_utf16().count() };
        if line_text.is_empty() {
            return (raw_u16, false);
        }
        let mut ctx = LineMatchCtx {
            body: line_text,
            whole_word,
            is_ascii: line_text.is_ascii(),
            line_idx,
            line_u16_start,
            previous_byte_end: 0,
            previous_utf16_end: 0,
            max_matches,
        };
        if let Some(regex) = regex_ref {
            for m in regex.find_iter(line_text) {
                if ctx.push_match(m.start(), m.end(), out) {
                    return (raw_u16, true);
                }
            }
        } else {
            // exact literal byte scan (skips regex engine entirely)
            let hay = line_text.as_bytes();
            let needle = query.as_bytes();
            if hay.len() >= query_len {
                let mut pos = 0usize;
                let last = hay.len() - query_len;
                while pos <= last {
                    let Some(relative_pos) = hay[pos..=last].iter().position(|&b| b == first_query_byte) else {
                        break;
                    };
                    let idx = pos + relative_pos;
                    if hay[idx..idx + query_len] == *needle {
                        if ctx.push_match(idx, idx + query_len, out) {
                            return (raw_u16, true);
                        }
                        pos = idx + query_len;
                    } else {
                        pos = idx + 1;
                    }
                }
            }
        }
        (raw_u16, false)
    };

    for chunk in rope.chunks() {
        let mut rest = chunk;
        while let Some(nl) = rest.find('\n') {
            let line_str = if line_buf.is_empty() {
                // fast path: entire line lives inside the current rope chunk!
                &rest[..nl]
            } else {
                line_buf.push_str(&rest[..nl]);
                &line_buf
            };
            let (raw_u16, done) = scan_line(line_str, line_idx, line_u16_start, &mut matches);
            if done {
                return Ok(matches);
            }
            line_u16_start += raw_u16 + 1;
            line_idx += 1;
            if !line_buf.is_empty() {
                line_buf.clear();
            }
            rest = &rest[nl + 1..];
        }
        if !rest.is_empty() {
            line_buf.push_str(rest);
        }
    }

    if !line_buf.is_empty() {
        let _ = scan_line(&line_buf, line_idx, line_u16_start, &mut matches);
    }
    Ok(matches)
}

fn replace_in_str(input: &str, regex: &Regex, replacement: &str, whole_word: bool, use_regex: bool, out: &mut String) -> usize {
    let mut last = 0usize;
    let mut count = 0usize;
    if use_regex {
        for caps in regex.captures_iter(input) {
            let Some(m) = caps.get(0) else { continue };
            let match_start = m.start();
            let match_end = m.end();
            if match_end <= match_start {
                continue;
            }
            if whole_word && !whole_word_ok(input, match_start, match_end) {
                continue;
            }
            out.push_str(&input[last..match_start]);
            caps.expand(replacement, out);
            last = match_end;
            count += 1;
        }
    } else {
        for m in regex.find_iter(input) {
            let match_start = m.start();
            let match_end = m.end();
            if match_end <= match_start {
                continue;
            }
            if whole_word && !whole_word_ok(input, match_start, match_end) {
                continue;
            }
            out.push_str(&input[last..match_start]);
            out.push_str(replacement);
            last = match_end;
            count += 1;
        }
    }
    if count > 0 {
        out.push_str(&input[last..]);
    }
    count
}

/// Replaces every occurrence of `query` in `rope`.
/// Returns `(new_rope, replaced_count)` or an error string for invalid regex.
pub fn replace_all(
    rope: &Rope,
    query: &str,
    replacement: &str,
    match_case: bool,
    whole_word: bool,
    use_regex: bool,
) -> Result<(Rope, usize), String> {
    if query.is_empty() || rope.byte_len() == 0 {
        return Ok((rope.clone(), 0));
    }

    let pattern = if use_regex { query.to_string() } else { regex::escape(query) };
    let regex = RegexBuilder::new(&pattern)
        .case_insensitive(!match_case)
        .build()
        .map_err(|e| e.to_string().lines().next().unwrap_or("Invalid regex").to_string())?;

    let needs_full_text = use_regex
        && (query.contains("\\n")
            || query.contains('\n')
            || query.contains("\\r")
            || query.contains("\\s")
            || query.contains("(?s")
            || query.contains("(?m"));

    if needs_full_text {
        let full = rope.to_string();
        let mut out = String::with_capacity(full.len());
        let count = replace_in_str(&full, &regex, replacement, whole_word, use_regex, &mut out);
        return if count == 0 {
            Ok((rope.clone(), 0))
        } else {
            Ok((Rope::from(out), count))
        };
    }

    let mut builder = RopeBuilder::new();
    let mut line_buf = String::with_capacity(128);
    let mut out_line = String::with_capacity(128);
    let mut total_replaced = 0usize;

    let mut process_line = |raw: &str, has_nl: bool| {
        let body = raw.strip_suffix('\r').unwrap_or(raw);
        let eol = if raw.ends_with('\r') {
            if has_nl { "\r\n" } else { "\r" }
        } else if has_nl {
            "\n"
        } else {
            ""
        };

        out_line.clear();
        let replaced = replace_in_str(body, &regex, replacement, whole_word, use_regex, &mut out_line);
        if replaced > 0 {
            builder.append(&out_line);
            builder.append(eol);
            total_replaced += replaced;
        } else {
            builder.append(raw);
            if has_nl {
                builder.append("\n");
            }
        }
    };

    for chunk in rope.chunks() {
        let mut rest = chunk;
        while let Some(nl) = rest.find('\n') {
            let line_str = if line_buf.is_empty() {
                &rest[..nl]
            } else {
                line_buf.push_str(&rest[..nl]);
                &line_buf
            };
            process_line(line_str, true);
            if !line_buf.is_empty() {
                line_buf.clear();
            }
            rest = &rest[nl + 1..];
        }
        if !rest.is_empty() {
            line_buf.push_str(rest);
        }
    }

    if !line_buf.is_empty() {
        process_line(&line_buf, false);
    }

    if total_replaced == 0 {
        Ok((rope.clone(), 0))
    } else {
        Ok((builder.build(), total_replaced))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_case_insensitive_whole_word_and_regex() {
        let rope = Rope::from("foo fooBar FOO\nbar foo_baz\nlet x = 42;");

        let ci = find_all(&rope, "foo", false, false, false, 100).unwrap();
        assert_eq!(ci.len(), 4);
        assert_eq!(
            ci[0],
            SearchMatch {
                start_utf16: 0,
                end_utf16: 3,
                start_line: 0,
                start_col_utf16: 0,
                end_line: 0,
                end_col_utf16: 3
            }
        );
        assert_eq!(
            ci[2],
            SearchMatch {
                start_utf16: 11,
                end_utf16: 14,
                start_line: 0,
                start_col_utf16: 11,
                end_line: 0,
                end_col_utf16: 14
            }
        );
        assert_eq!(
            ci[3],
            SearchMatch {
                start_utf16: 19,
                end_utf16: 22,
                start_line: 1,
                start_col_utf16: 4,
                end_line: 1,
                end_col_utf16: 7
            }
        );

        let ww = find_all(&rope, "foo", true, true, false, 100).unwrap();
        assert_eq!(
            ww,
            vec![SearchMatch {
                start_utf16: 0,
                end_utf16: 3,
                start_line: 0,
                start_col_utf16: 0,
                end_line: 0,
                end_col_utf16: 3
            }]
        );

        let rx = find_all(&rope, r"\d+", false, false, true, 100).unwrap();
        assert_eq!(
            rx,
            vec![SearchMatch {
                start_utf16: 35,
                end_utf16: 37,
                start_line: 2,
                start_col_utf16: 8,
                end_line: 2,
                end_col_utf16: 10
            }]
        );

        assert!(find_all(&rope, "[unclosed", false, false, true, 100).is_err());
        assert!(find_all(&rope, "^", false, false, true, 100).unwrap().is_empty());
    }

    #[test]
    fn handles_multiline_regex_and_utf16_surrogates() {
        let rope = Rope::from("a 😀 foo\nbar");
        let lit = find_all(&rope, "foo", true, false, false, 100).unwrap();
        // 'a' (1) + ' ' (1) + '😀' (2 UTF-16) + ' ' (1) = 5
        assert_eq!(
            lit,
            vec![SearchMatch {
                start_utf16: 5,
                end_utf16: 8,
                start_line: 0,
                start_col_utf16: 5,
                end_line: 0,
                end_col_utf16: 8
            }]
        );

        let ml = find_all(&rope, r"foo\nbar", true, false, true, 100).unwrap();
        assert_eq!(
            ml,
            vec![SearchMatch {
                start_utf16: 5,
                end_utf16: 12,
                start_line: 0,
                start_col_utf16: 5,
                end_line: 1,
                end_col_utf16: 3
            }]
        );
    }

    #[test]
    fn replaces_all_preserving_crlf_whole_word_and_regex_groups() {
        let rope = Rope::from("foo fooBar FOO\r\nbar foo_baz\nlet x = 42;");

        let (r1, c1) = replace_all(&rope, "foo", "qux", true, true, false).unwrap();
        assert_eq!(c1, 1);
        assert_eq!(r1.to_string(), "qux fooBar FOO\r\nbar foo_baz\nlet x = 42;");

        // Literal mode must not expand $1.
        let (r2, c2) = replace_all(&rope, "FOO", "$1", true, false, false).unwrap();
        assert_eq!(c2, 1);
        assert_eq!(r2.to_string(), "foo fooBar $1\r\nbar foo_baz\nlet x = 42;");

        // Regex mode expands capture groups.
        let (r3, c3) = replace_all(&rope, r"(\d+)", "num($1)", false, false, true).unwrap();
        assert_eq!(c3, 1);
        assert_eq!(r3.to_string(), "foo fooBar FOO\r\nbar foo_baz\nlet x = num(42);");

        // No match returns 0 cleanly.
        let (r4, c4) = replace_all(&rope, "missing", "x", true, false, false).unwrap();
        assert_eq!(c4, 0);
        assert_eq!(r4.to_string(), rope.to_string());

        // Multiline regex replace.
        let (r5, c5) = replace_all(&rope, r"foo_baz\nlet", "replaced", true, false, true).unwrap();
        assert_eq!(c5, 1);
        assert_eq!(r5.to_string(), "foo fooBar FOO\r\nbar replaced x = 42;");

        // Invalid regex returns error.
        assert!(replace_all(&rope, "[bad", "x", false, false, true).is_err());
    }
}
