use crop::Rope;
use imara_diff::{Algorithm, Diff, InternedInput, TokenSource};

#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum DiffOpKind {
    Equal = 0,
    Delete = 1,
    Insert = 2,
    Replace = 3,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct DiffOp {
    pub kind: DiffOpKind,
    pub old_start: usize,
    pub old_end: usize,
    pub new_start: usize,
    pub new_end: usize,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct InlineSpan {
    /// `0` = original (old), `1` = modified (new)
    pub side: u8,
    pub line: usize,
    pub start_utf16: usize,
    pub end_utf16: usize,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DiffOutput {
    pub ops: Vec<DiffOp>,
    pub inline_spans: Vec<InlineSpan>,
}

impl DiffOutput {
    /// Packs the diff result into a flat `Vec<i32>`:
    /// - Header (2 ints): `[op_count, inline_span_count]`
    /// - Ops (`op_count * 5` ints): `[kind, old_start, old_end, new_start, new_end]`
    /// - Inline spans (`inline_span_count * 4` ints): `[side, line, start_utf16, end_utf16]`
    pub fn pack(&self) -> Vec<i32> {
        let mut out = Vec::with_capacity(2 + self.ops.len() * 5 + self.inline_spans.len() * 4);
        out.push(self.ops.len() as i32);
        out.push(self.inline_spans.len() as i32);
        for op in &self.ops {
            out.push(op.kind as i32);
            out.push(op.old_start as i32);
            out.push(op.old_end as i32);
            out.push(op.new_start as i32);
            out.push(op.new_end as i32);
        }
        for sp in &self.inline_spans {
            out.push(sp.side as i32);
            out.push(sp.line as i32);
            out.push(sp.start_utf16 as i32);
            out.push(sp.end_utf16 as i32);
        }
        out
    }
}

const MAX_INLINE_PAIRS_PER_HUNK: usize = 128;
const MAX_INLINE_LINE_BYTES: usize = 1_024;

pub fn diff_ropes(orig: &Rope, modified: &Rope, ignore_whitespace: bool, include_inline: bool) -> DiffOutput {
    // fast path for identical ropes when whitespace matters
    if !ignore_whitespace && orig.byte_len() == modified.byte_len() && ropes_equal(orig, modified) {
        let n = count_rope_lines(orig);
        return DiffOutput {
            ops: if n == 0 {
                Vec::new()
            } else {
                vec![DiffOp {
                    kind: DiffOpKind::Equal,
                    old_start: 0,
                    old_end: n,
                    new_start: 0,
                    new_end: n,
                }]
            },
            inline_spans: Vec::new(),
        };
    }

    // Trim shared whole-line prefix and suffix directly over Rope chunks so typical edits
    // in huge files only materialize the differing middle window instead of both full ropes.
    if !ignore_whitespace {
        let orig_len = orig.byte_len();
        let mod_len = modified.byte_len();
        let (prefix_lines, prefix_bytes) = common_prefix_whole_lines(orig, modified);
        let (suffix_lines, orig_mid_end, mod_mid_end) = common_suffix_whole_lines(orig, modified, prefix_bytes);

        let old_lines = RopeLines::from_byte_range(orig, prefix_bytes, orig_mid_end);
        let new_lines = RopeLines::from_byte_range(modified, prefix_bytes, mod_mid_end);
        let old_refs = old_lines.as_refs();
        let new_refs = new_lines.as_refs();

        let mut mid = diff_line_refs(&old_refs, &new_refs, false, include_inline);
        if prefix_lines > 0 || suffix_lines > 0 {
            let mut ops = Vec::with_capacity(mid.ops.len() + 2);
            if prefix_lines > 0 {
                ops.push(DiffOp {
                    kind: DiffOpKind::Equal,
                    old_start: 0,
                    old_end: prefix_lines,
                    new_start: 0,
                    new_end: prefix_lines,
                });
            }
            for mut op in mid.ops {
                op.old_start += prefix_lines;
                op.old_end += prefix_lines;
                op.new_start += prefix_lines;
                op.new_end += prefix_lines;
                if let Some(last) = ops.last_mut()
                    && last.kind == DiffOpKind::Equal
                    && op.kind == DiffOpKind::Equal
                {
                    last.old_end = op.old_end;
                    last.new_end = op.new_end;
                } else {
                    ops.push(op);
                }
            }
            if suffix_lines > 0 {
                let old_total = prefix_lines + old_refs.len() + suffix_lines;
                let new_total = prefix_lines + new_refs.len() + suffix_lines;
                let old_suf_start = prefix_lines + old_refs.len();
                let new_suf_start = prefix_lines + new_refs.len();
                if let Some(last) = ops.last_mut()
                    && last.kind == DiffOpKind::Equal
                {
                    last.old_end = old_total;
                    last.new_end = new_total;
                } else {
                    ops.push(DiffOp {
                        kind: DiffOpKind::Equal,
                        old_start: old_suf_start,
                        old_end: old_total,
                        new_start: new_suf_start,
                        new_end: new_total,
                    });
                }
            }
            for sp in &mut mid.inline_spans {
                sp.line += prefix_lines;
            }
            let _ = (orig_len, mod_len);
            return DiffOutput {
                ops,
                inline_spans: mid.inline_spans,
            };
        }
        return mid;
    }

    let old_lines = RopeLines::from_rope(orig);
    let new_lines = RopeLines::from_rope(modified);
    let old_refs = old_lines.as_refs();
    let new_refs = new_lines.as_refs();
    diff_line_refs(&old_refs, &new_refs, ignore_whitespace, include_inline)
}

/// Scans shared leading bytes across both ropes and snaps back to the last complete `\n` boundary.
fn common_prefix_whole_lines(a: &Rope, b: &Rope) -> (usize, usize) {
    let mut ai = a.chunks().map(str::as_bytes);
    let mut bi = b.chunks().map(str::as_bytes);
    let mut ac: &[u8] = &[];
    let mut bc: &[u8] = &[];
    let mut matched_bytes = 0usize;
    let mut matched_lines = 0usize;
    let mut last_nl_bytes = 0usize;
    let mut last_nl_lines = 0usize;

    loop {
        if ac.is_empty() {
            let Some(next) = ai.next() else { break };
            ac = next;
        }
        if bc.is_empty() {
            let Some(next) = bi.next() else { break };
            bc = next;
        }
        let n = ac.len().min(bc.len());
        let eq = if ac[..n] == bc[..n] {
            n
        } else {
            ac[..n].iter().zip(&bc[..n]).position(|(x, y)| x != y).unwrap_or(n)
        };
        let slice = &ac[..eq];
        if let Some(rel) = slice.iter().rposition(|&b| b == b'\n') {
            let nl_in_slice = slice[..=rel].iter().filter(|&&b| b == b'\n').count();
            last_nl_bytes = matched_bytes + rel + 1;
            last_nl_lines = matched_lines + nl_in_slice;
            matched_lines = last_nl_lines;
        }
        matched_bytes += eq;
        if eq < n {
            break;
        }
        ac = &ac[n..];
        bc = &bc[n..];
    }
    (last_nl_lines, last_nl_bytes)
}

/// Scans shared trailing bytes in `[prefix_bytes..end]` and snaps forward to the first complete line boundary.
fn common_suffix_whole_lines(a: &Rope, b: &Rope, prefix_bytes: usize) -> (usize, usize, usize) {
    let a_len = a.byte_len();
    let b_len = b.byte_len();
    let a_rem = a_len.saturating_sub(prefix_bytes);
    let b_rem = b_len.saturating_sub(prefix_bytes);
    let max_suf = a_rem.min(b_rem);
    if max_suf == 0 {
        return (0, a_len, b_len);
    }

    const BLOCK: usize = 64 * 1024;
    let mut a_buf = Vec::with_capacity(BLOCK);
    let mut b_buf = Vec::with_capacity(BLOCK);
    let mut suf_len = 0usize;
    let mut matched = false;

    while suf_len < max_suf {
        let take = BLOCK.min(max_suf - suf_len);
        let a_start = a_len - suf_len - take;
        let b_start = b_len - suf_len - take;
        a_buf.clear();
        b_buf.clear();
        for ch in a.byte_slice(a_start..a_len - suf_len).chunks() {
            a_buf.extend_from_slice(ch.as_bytes());
        }
        for ch in b.byte_slice(b_start..b_len - suf_len).chunks() {
            b_buf.extend_from_slice(ch.as_bytes());
        }
        let mut eq = 0usize;
        while eq < take && a_buf[take - 1 - eq] == b_buf[take - 1 - eq] {
            eq += 1;
        }
        suf_len += eq;
        if eq < take {
            matched = true;
            break;
        }
    }
    let _ = matched;
    if suf_len == 0 {
        return (0, a_len, b_len);
    }

    let mut a_suf_start = a_len - suf_len;
    let mut b_suf_start = b_len - suf_len;

    // Check if the match already starts cleanly on a line boundary in BOTH ropes.
    let starts_on_line = |rope: &Rope, pos: usize| -> bool {
        if pos == prefix_bytes {
            return true;
        }
        rope.byte_slice(pos - 1..pos)
            .chunks()
            .next()
            .and_then(|s| s.as_bytes().first())
            .is_some_and(|&b| b == b'\n')
    };

    if !(starts_on_line(a, a_suf_start) && starts_on_line(b, b_suf_start)) {
        // Advance past the partial line to the next '\n' (inclusive).
        let mut skip = 0usize;
        let mut found_nl = false;
        for ch in a.byte_slice(a_suf_start..a_len).chunks() {
            if let Some(pos) = ch.as_bytes().iter().position(|&x| x == b'\n') {
                skip += pos + 1;
                found_nl = true;
                break;
            }
            skip += ch.len();
        }
        if !found_nl || a_suf_start + skip >= a_len || b_suf_start + skip >= b_len {
            return (0, a_len, b_len);
        }
        a_suf_start += skip;
        b_suf_start += skip;
    }

    let suf_lines = count_slice_lines(a, a_suf_start, a_len);
    (suf_lines, a_suf_start, b_suf_start)
}

fn count_slice_lines(rope: &Rope, start: usize, end: usize) -> usize {
    if end <= start {
        return 0;
    }
    let mut newlines = 0usize;
    let mut last_byte = 0u8;
    for chunk in rope.byte_slice(start..end).chunks() {
        let bytes = chunk.as_bytes();
        newlines += bytes.iter().filter(|&&b| b == b'\n').count();
        if let Some(&b) = bytes.last() {
            last_byte = b;
        }
    }
    if last_byte == b'\n' { newlines } else { newlines + 1 }
}

struct RopeLines {
    buf: String,
    ranges: Vec<(usize, usize)>,
}

impl RopeLines {
    fn from_rope(rope: &Rope) -> Self {
        Self::from_byte_range(rope, 0, rope.byte_len())
    }

    /// Collects lines in byte range `[start_byte, end_byte)` into a contiguous buffer.
    fn from_byte_range(rope: &Rope, start_byte: usize, end_byte: usize) -> Self {
        let len = end_byte.saturating_sub(start_byte);
        if len == 0 {
            return Self {
                buf: String::new(),
                ranges: Vec::new(),
            };
        }
        let mut buf = String::with_capacity(len);
        for chunk in rope.byte_slice(start_byte..end_byte).chunks() {
            buf.push_str(chunk);
        }
        let bytes = buf.as_bytes();
        let mut ranges = Vec::with_capacity((len / 32).max(16));
        let mut start = 0usize;
        let mut i = 0usize;
        while i < bytes.len() {
            if bytes[i] == b'\n' {
                let end = if i > start && bytes[i - 1] == b'\r' { i - 1 } else { i };
                ranges.push((start, end));
                start = i + 1;
            }
            i += 1;
        }
        if start < bytes.len() {
            let end = if bytes[bytes.len() - 1] == b'\r' { bytes.len() - 1 } else { bytes.len() };
            ranges.push((start, end));
        }
        Self { buf, ranges }
    }

    fn as_refs(&self) -> Vec<&str> {
        self.ranges.iter().map(|&(s, e)| &self.buf[s..e]).collect()
    }
}

struct RawLineSource<'a> {
    lines: &'a [&'a str],
}

impl<'a> TokenSource for RawLineSource<'a> {
    type Token = &'a [u8];
    type Tokenizer = std::iter::Map<std::slice::Iter<'a, &'a str>, fn(&&'a str) -> &'a [u8]>;

    fn tokenize(&self) -> Self::Tokenizer {
        self.lines.iter().map(|s| s.as_bytes())
    }

    fn estimate_tokens(&self) -> u32 {
        self.lines.len() as u32
    }
}

struct NormalizedLineSource<'a> {
    lines: &'a [&'a str],
}

impl<'a> TokenSource for NormalizedLineSource<'a> {
    type Token = Vec<u8>;
    type Tokenizer = std::iter::Map<std::slice::Iter<'a, &'a str>, fn(&&'a str) -> Vec<u8>>;

    fn tokenize(&self) -> Self::Tokenizer {
        self.lines.iter().map(|s| normalize_ws(s).into_bytes())
    }

    fn estimate_tokens(&self) -> u32 {
        self.lines.len() as u32
    }
}

fn diff_line_refs(old_lines: &[&str], new_lines: &[&str], ignore_whitespace: bool, include_inline: bool) -> DiffOutput {
    let old_len = old_lines.len();
    let new_len = new_lines.len();
    if old_len == 0 && new_len == 0 {
        return DiffOutput {
            ops: Vec::new(),
            inline_spans: Vec::new(),
        };
    }

    let mut ops = Vec::new();
    if ignore_whitespace {
        let input = InternedInput::new(NormalizedLineSource { lines: old_lines }, NormalizedLineSource { lines: new_lines });
        let mut diff = Diff::compute(Algorithm::Histogram, &input);
        diff.postprocess_lines(&input);
        collect_ops(&diff, old_len, new_len, &mut ops);
    } else {
        let input = InternedInput::new(RawLineSource { lines: old_lines }, RawLineSource { lines: new_lines });
        let mut diff = Diff::compute(Algorithm::Histogram, &input);
        diff.postprocess_lines(&input);
        collect_ops(&diff, old_len, new_len, &mut ops);
    }

    let mut inline_spans = Vec::new();
    if include_inline {
        // reuse one InternedInput & token buffers across all Replace line pairs (eliminates
        // hundreds of HashMap allocations on large diffs)
        let mut inline_input: InternedInput<&str> = InternedInput::default();
        let mut old_toks: Vec<Token<'_>> = Vec::with_capacity(64);
        let mut new_toks: Vec<Token<'_>> = Vec::with_capacity(64);
        let mut old_strs: Vec<&str> = Vec::with_capacity(64);
        let mut new_strs: Vec<&str> = Vec::with_capacity(64);
        for op in &ops {
            if op.kind != DiffOpKind::Replace {
                continue;
            }
            let pairs = (op.old_end - op.old_start).min(op.new_end - op.new_start).min(MAX_INLINE_PAIRS_PER_HUNK);
            for k in 0..pairs {
                let old_line = op.old_start + k;
                let new_line = op.new_start + k;
                compute_inline_diff(
                    old_lines[old_line],
                    new_lines[new_line],
                    old_line,
                    new_line,
                    &mut inline_input,
                    &mut old_toks,
                    &mut new_toks,
                    &mut old_strs,
                    &mut new_strs,
                    &mut inline_spans,
                );
            }
        }
    }

    DiffOutput { ops, inline_spans }
}

fn collect_ops(diff: &Diff, old_len: usize, new_len: usize, ops: &mut Vec<DiffOp>) {
    let mut old_pos = 0usize;
    let mut new_pos = 0usize;

    for hunk in diff.hunks() {
        let before_start = hunk.before.start as usize;
        let before_end = hunk.before.end as usize;
        let after_start = hunk.after.start as usize;
        let after_end = hunk.after.end as usize;

        if before_start > old_pos || after_start > new_pos {
            push_equal_op(ops, old_pos, new_pos, before_start, after_start);
        }

        let kind = match (before_start < before_end, after_start < after_end) {
            (true, false) => DiffOpKind::Delete,
            (false, true) => DiffOpKind::Insert,
            (true, true) => DiffOpKind::Replace,
            (false, false) => DiffOpKind::Equal,
        };

        if kind != DiffOpKind::Equal {
            ops.push(DiffOp {
                kind,
                old_start: before_start,
                old_end: before_end,
                new_start: after_start,
                new_end: after_end,
            });
        }

        old_pos = before_end;
        new_pos = after_end;
    }

    if old_pos < old_len || new_pos < new_len {
        push_equal_op(ops, old_pos, new_pos, old_len, new_len);
    }
}

fn push_equal_op(ops: &mut Vec<DiffOp>, old_start: usize, new_start: usize, old_end: usize, new_end: usize) {
    let len = (old_end - old_start).min(new_end - new_start);

    if len == 0 {
        return;
    }

    ops.push(DiffOp {
        kind: DiffOpKind::Equal,
        old_start,
        old_end: old_start + len,
        new_start,
        new_end: new_start + len,
    });
}

fn ropes_equal(left: &Rope, right: &Rope) -> bool {
    let mut left_chunks = left.chunks();
    let mut right_chunks = right.chunks();

    let mut left_chunk = left_chunks.next().map(str::as_bytes);
    let mut right_chunk = right_chunks.next().map(str::as_bytes);

    let mut left_offset = 0usize;
    let mut right_offset = 0usize;

    loop {
        match (left_chunk, right_chunk) {
            (Some(left_bytes), Some(right_bytes)) => {
                let compare_len = (left_bytes.len() - left_offset).min(right_bytes.len() - right_offset);

                if left_bytes[left_offset..left_offset + compare_len] != right_bytes[right_offset..right_offset + compare_len] {
                    return false;
                }

                left_offset += compare_len;
                right_offset += compare_len;

                if left_offset == left_bytes.len() {
                    left_chunk = left_chunks.next().map(str::as_bytes);
                    left_offset = 0;
                }

                if right_offset == right_bytes.len() {
                    right_chunk = right_chunks.next().map(str::as_bytes);
                    right_offset = 0;
                }
            }
            (None, None) => return true,
            _ => return false,
        }
    }
}

pub(crate) fn count_rope_lines(rope: &Rope) -> usize {
    if rope.byte_len() == 0 {
        return 0;
    }

    let mut count = 0usize;
    let mut last_byte = 0u8;

    for chunk in rope.chunks() {
        let bytes = chunk.as_bytes();
        for &b in bytes {
            if b == b'\n' {
                count += 1;
            }
        }
        if let Some(&b) = bytes.last() {
            last_byte = b;
        }
    }

    if last_byte != b'\n' { count + 1 } else { count }
}

fn normalize_ws(line: &str) -> String {
    let mut out = String::with_capacity(line.len());
    let mut in_ws = false;

    for ch in line.trim().chars() {
        if ch.is_whitespace() {
            if !in_ws {
                out.push(' ');
                in_ws = true;
            }
        } else {
            out.push(ch);
            in_ws = false;
        }
    }
    out
}

struct Token<'a> {
    text: &'a str,
    start_utf16: usize,
    end_utf16: usize,
}

fn tokenize_line<'a>(s: &'a str, out: &mut Vec<Token<'a>>) {
    out.clear();

    let mut iter = s.char_indices().peekable();
    let mut utf16 = 0usize;
    while let Some(&(start_byte, ch)) = iter.peek() {
        let cat = char_category(ch);
        let tok_start_u16 = utf16;
        let mut end_byte = start_byte;
        while let Some(&(b, c)) = iter.peek() {
            if char_category(c) != cat {
                break;
            }
            end_byte = b + c.len_utf8();
            utf16 += c.len_utf16();
            iter.next();
            if cat == 2 {
                break;
            }
        }
        out.push(Token {
            text: &s[start_byte..end_byte],
            start_utf16: tok_start_u16,
            end_utf16: utf16,
        });
    }
}

#[inline]
fn char_category(ch: char) -> u8 {
    if ch.is_alphanumeric() || ch == '_' {
        0
    } else if ch.is_whitespace() {
        1
    } else {
        2
    }
}

#[allow(clippy::too_many_arguments)]
fn compute_inline_diff<'a>(
    old_str: &'a str,
    new_str: &'a str,
    old_line: usize,
    new_line: usize,
    input: &mut InternedInput<&'a str>,
    old_toks: &mut Vec<Token<'a>>,
    new_toks: &mut Vec<Token<'a>>,
    old_strs: &mut Vec<&'a str>,
    new_strs: &mut Vec<&'a str>,
    out: &mut Vec<InlineSpan>,
) {
    if old_str == new_str {
        return;
    }
    if old_str.len() > MAX_INLINE_LINE_BYTES || new_str.len() > MAX_INLINE_LINE_BYTES {
        push_prefix_suffix_inline(old_str, new_str, old_line, new_line, out);
        return;
    }
    tokenize_line(old_str, old_toks);
    tokenize_line(new_str, new_toks);
    old_strs.clear();
    old_strs.extend(old_toks.iter().map(|t| t.text));
    new_strs.clear();
    new_strs.extend(new_toks.iter().map(|t| t.text));

    input.clear();
    input.update_before(old_strs.iter().copied());
    input.update_after(new_strs.iter().copied());
    let diff = Diff::compute(Algorithm::Myers, input);
    for hunk in diff.hunks() {
        let before_start = hunk.before.start as usize;
        let before_end = hunk.before.end as usize;
        let after_start = hunk.after.start as usize;
        let after_end = hunk.after.end as usize;

        if before_start < before_end {
            let start_utf16 = old_toks[before_start].start_utf16;
            let end_utf16 = old_toks[before_end - 1].end_utf16;

            if end_utf16 > start_utf16 {
                out.push(InlineSpan {
                    side: 0,
                    line: old_line,
                    start_utf16,
                    end_utf16,
                });
            }
        }

        if after_start < after_end {
            let start_utf16 = new_toks[after_start].start_utf16;
            let end_utf16 = new_toks[after_end - 1].end_utf16;

            if end_utf16 > start_utf16 {
                out.push(InlineSpan {
                    side: 1,
                    line: new_line,
                    start_utf16,
                    end_utf16,
                });
            }
        }
    }
}

fn push_prefix_suffix_inline(old_str: &str, new_str: &str, old_line: usize, new_line: usize, out: &mut Vec<InlineSpan>) {
    let old_chars: Vec<char> = old_str.chars().collect();
    let new_chars: Vec<char> = new_str.chars().collect();

    let mut pre = 0usize;
    let mut pre_u16 = 0usize;
    while pre < old_chars.len() && pre < new_chars.len() && old_chars[pre] == new_chars[pre] {
        pre_u16 += old_chars[pre].len_utf16();
        pre += 1;
    }

    let mut suf = 0usize;
    let mut suf_u16 = 0usize;
    while suf < old_chars.len() - pre && suf < new_chars.len() - pre && old_chars[old_chars.len() - 1 - suf] == new_chars[new_chars.len() - 1 - suf] {
        suf_u16 += old_chars[old_chars.len() - 1 - suf].len_utf16();
        suf += 1;
    }

    let old_total_u16: usize = old_chars.iter().map(|c| c.len_utf16()).sum();
    let new_total_u16: usize = new_chars.iter().map(|c| c.len_utf16()).sum();
    let old_end = old_total_u16.saturating_sub(suf_u16);
    let new_end = new_total_u16.saturating_sub(suf_u16);

    if old_end > pre_u16 {
        out.push(InlineSpan {
            side: 0,
            line: old_line,
            start_utf16: pre_u16,
            end_utf16: old_end,
        });
    }

    if new_end > pre_u16 {
        out.push(InlineSpan {
            side: 1,
            line: new_line,
            start_utf16: pre_u16,
            end_utf16: new_end,
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn identical_and_empty_ropes() {
        let empty = Rope::from("");
        let out = diff_ropes(&empty, &empty, false, true);
        assert!(out.ops.is_empty());
        assert!(out.inline_spans.is_empty());

        let same = Rope::from("fn main() {\n    println!(\"hi\");\n}\n");
        let out = diff_ropes(&same, &same, false, true);
        assert_eq!(out.ops.len(), 1);
        assert_eq!(out.ops[0].kind, DiffOpKind::Equal);
        assert_eq!(out.ops[0].old_end, 3);
        assert!(out.inline_spans.is_empty());
    }

    #[test]
    fn replace_produces_utf16_inline_spans_with_unicode() {
        fn slice_utf16(line: &str, start: usize, end: usize) -> String {
            let units: Vec<u16> = line.encode_utf16().collect();
            String::from_utf16(&units[start..end]).unwrap()
        }

        let old = Rope::from("let emoji = \"😀\";\nlet s = \"😀\"; let name = foo_bar();\n");
        let new = Rope::from("let emoji = \"😀\";\nlet s = \"😀\"; let name = foo_baz();\n");
        let out = diff_ropes(&old, &new, false, true);
        assert_eq!(out.ops.len(), 2);
        assert_eq!(out.ops[0].kind, DiffOpKind::Equal);
        assert_eq!(out.ops[1].kind, DiffOpKind::Replace);
        let old_line = old.raw_lines().nth(1).unwrap().to_string();
        let new_line = new.raw_lines().nth(1).unwrap().to_string();
        assert!(
            out.inline_spans
                .iter()
                .any(|s| { s.side == 0 && s.line == 1 && slice_utf16(&old_line, s.start_utf16, s.end_utf16) == "foo_bar" })
        );
        assert!(
            out.inline_spans
                .iter()
                .any(|s| { s.side == 1 && s.line == 1 && slice_utf16(&new_line, s.start_utf16, s.end_utf16) == "foo_baz" })
        );
    }

    #[test]
    fn ignore_whitespace_collapses_spacing_diffs() {
        let old = Rope::from("let   x = 1;\nlet y = 2;\n");
        let new = Rope::from("  let x = 1;  \nlet y = 2;\n");
        let strict = diff_ropes(&old, &new, false, false);
        assert!(strict.ops.iter().any(|o| o.kind == DiffOpKind::Replace));
        let relaxed = diff_ropes(&old, &new, true, false);
        assert_eq!(relaxed.ops.len(), 1);
        assert_eq!(relaxed.ops[0].kind, DiffOpKind::Equal);
    }

    #[test]
    fn pure_insert_and_delete() {
        let old = Rope::from("a\nb\nc\n");
        let ins = Rope::from("a\nb\nx\ny\nc\n");
        let out = diff_ropes(&old, &ins, false, false);
        assert!(out.ops.iter().any(|o| o.kind == DiffOpKind::Insert && o.new_start == 2 && o.new_end == 4));

        let out_del = diff_ropes(&ins, &old, false, false);
        assert!(
            out_del
                .ops
                .iter()
                .any(|o| o.kind == DiffOpKind::Delete && o.old_start == 2 && o.old_end == 4)
        );
    }

    #[test]
    fn histogram_handles_large_multi_hunk_diff_beyond_myers_budget() {
        let mut old_s = String::new();
        let mut new_s = String::new();
        for i in 0..3_000 {
            old_s.push_str(&format!("fn item_{i}(x: i32) -> i32 {{ x + {i} }}\n"));
            if i % 200 == 50 {
                new_s.push_str(&format!("fn item_{i}(x: i64) -> i64 {{ x * 2 + {i} }}\n"));
            } else {
                new_s.push_str(&format!("fn item_{i}(x: i32) -> i32 {{ x + {i} }}\n"));
            }
        }
        let old = Rope::from(old_s);
        let new = Rope::from(new_s);
        let out = diff_ropes(&old, &new, false, true);
        let replaces: Vec<_> = out.ops.iter().filter(|o| o.kind == DiffOpKind::Replace).collect();
        assert_eq!(replaces.len(), 15, "expected 15 small Replace hunks, got {}", replaces.len());
        assert!(replaces.iter().all(|o| o.old_end - o.old_start == 1 && o.new_end - o.new_start == 1));
    }

    #[test]
    fn histogram_handles_repeated_boilerplate_and_massive_replace() {
        let mut old_s = String::new();
        let mut new_s = String::new();
        for i in 0..100 {
            old_s.push_str("    // common boilerplate\n");
            old_s.push_str(&format!("    let old_val_{i} = {i};\n"));
            new_s.push_str("    // common boilerplate\n");
            new_s.push_str(&format!("    let new_val_{i} = {i};\n"));
        }
        let out = diff_ropes(&Rope::from(old_s), &Rope::from(new_s), false, false);
        assert!(out.ops.iter().any(|o| o.kind == DiffOpKind::Equal));
        assert!(out.ops.iter().any(|o| o.kind == DiffOpKind::Replace));
    }
}
