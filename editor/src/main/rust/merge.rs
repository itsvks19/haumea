use crate::diff::{self, DiffOp, DiffOpKind, count_rope_lines};
use crop::Rope;

#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum MergeHunkKind {
    Equal = 0,
    OursOnly = 1,
    TheirsOnly = 2,
    BothSame = 3,
    Conflict = 4,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct MergeHunk {
    pub kind: MergeHunkKind,
    pub base_start: usize,
    pub base_end: usize,
    pub ours_start: usize,
    pub ours_end: usize,
    pub theirs_start: usize,
    pub theirs_end: usize,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct MergeOutput {
    pub hunks: Vec<MergeHunk>,
}

impl MergeOutput {
    /// Packs the merge output into a flat `Vec<i32>`:
    /// - Header (1 int): `[hunk_count]`
    /// - Hunks (`hunk_count * 7` ints):
    ///   `[kind, base_start, base_end, ours_start, ours_end, theirs_start, theirs_end]`
    pub fn pack(&self) -> Vec<i32> {
        let mut out = Vec::with_capacity(1 + self.hunks.len() * 7);
        out.push(self.hunks.len() as i32);
        for h in &self.hunks {
            out.push(h.kind as i32);
            out.push(h.base_start as i32);
            out.push(h.base_end as i32);
            out.push(h.ours_start as i32);
            out.push(h.ours_end as i32);
            out.push(h.theirs_start as i32);
            out.push(h.theirs_end as i32);
        }
        out
    }
}

/// Computes a standard diff3-style 3-way merge over `(base, ours, theirs)` ropes by aligning
/// `diff(base, ours)` and `diff(base, theirs)` along the shared `base` coordinate axis.
///
/// Overlapping changes that produce identical lines on both sides collapse cleanly into
/// `MergeHunkKind::BothSame` (false conflict avoidance)
pub fn merge3_ropes(base: &Rope, ours: &Rope, theirs: &Rope, ignore_whitespace: bool) -> MergeOutput {
    let diff_ours = diff::diff_ropes(base, ours, ignore_whitespace, false);
    let diff_theirs = diff::diff_ropes(base, theirs, ignore_whitespace, false);

    let ours_changes = only_changes(&diff_ours.ops);
    let theirs_changes = only_changes(&diff_theirs.ops);

    let base_len = count_rope_lines(base);
    let ours_len = count_rope_lines(ours);
    let theirs_len = count_rope_lines(theirs);

    let mut ours_lines_cache: Option<Vec<String>> = None;
    let mut theirs_lines_cache: Option<Vec<String>> = None;

    let mut hunks = Vec::new();
    let mut base_pos = 0usize;
    let mut ours_pos = 0usize;
    let mut theirs_pos = 0usize;
    let mut ours_idx = 0usize;
    let mut theirs_idx = 0usize;

    while ours_idx < ours_changes.len() || theirs_idx < theirs_changes.len() {
        let our_change = ours_changes.get(ours_idx);
        let their_change = theirs_changes.get(theirs_idx);

        let cluster_start = match (our_change, their_change) {
            (Some(o), Some(t)) => o.old_start.min(t.old_start),
            (Some(o), None) => o.old_start,
            (None, Some(t)) => t.old_start,
            (None, None) => break,
        };

        // Emit clean Equal region leading up to this change cluster
        if cluster_start > base_pos {
            let len = cluster_start - base_pos;
            hunks.push(MergeHunk {
                kind: MergeHunkKind::Equal,
                base_start: base_pos,
                base_end: base_pos + len,
                ours_start: ours_pos,
                ours_end: ours_pos + len,
                theirs_start: theirs_pos,
                theirs_end: theirs_pos + len,
            });
            ours_pos += len;
            theirs_pos += len;
        }

        // gather all overlapping/touching changes from ours & theirs into one cluster
        let ours_cluster_start_idx = ours_idx;
        let theirs_cluster_start_idx = theirs_idx;
        let mut cluster_end = cluster_start;
        let mut has_ours = false;
        let mut has_theirs = false;

        if let Some(o) = our_change
            && o.old_start == cluster_start
        {
            cluster_end = cluster_end.max(o.old_end);
            ours_idx += 1;
            has_ours = true;
        }

        if let Some(t) = their_change
            && t.old_start == cluster_start
        {
            cluster_end = cluster_end.max(t.old_end);
            theirs_idx += 1;
            has_theirs = true;
        }

        loop {
            let mut extended = false;
            if let Some(o) = ours_changes.get(ours_idx)
                && o.old_start <= cluster_end
                && !(o.old_start == cluster_end && o.old_end == cluster_end && o.old_start > cluster_start)
            {
                cluster_end = cluster_end.max(o.old_end);
                ours_idx += 1;
                has_ours = true;
                extended = true;
            }
            if let Some(t) = theirs_changes.get(theirs_idx)
                && t.old_start <= cluster_end
                && !(t.old_start == cluster_end && t.old_end == cluster_end && t.old_start > cluster_start)
            {
                cluster_end = cluster_end.max(t.old_end);
                theirs_idx += 1;
                has_theirs = true;
                extended = true;
            }
            if !extended {
                break;
            }
        }

        let ours_end = compute_mapped_end(&ours_changes[ours_cluster_start_idx..ours_idx], cluster_start, cluster_end, ours_pos);
        let theirs_end = compute_mapped_end(
            &theirs_changes[theirs_cluster_start_idx..theirs_idx],
            cluster_start,
            cluster_end,
            theirs_pos,
        );

        let kind = match (has_ours, has_theirs) {
            (true, false) => MergeHunkKind::OursOnly,
            (false, true) => MergeHunkKind::TheirsOnly,
            (true, true) => {
                let ours_lines = ours_lines_cache.get_or_insert_with(|| rope_lines(ours));
                let theirs_lines = theirs_lines_cache.get_or_insert_with(|| rope_lines(theirs));
                let ours_slice = &ours_lines[ours_pos.min(ours_lines.len())..ours_end.min(ours_lines.len())];
                let theirs_slice = &theirs_lines[theirs_pos.min(theirs_lines.len())..theirs_end.min(theirs_lines.len())];

                if slices_equal(ours_slice, theirs_slice, ignore_whitespace) {
                    MergeHunkKind::BothSame
                } else {
                    MergeHunkKind::Conflict
                }
            }
            (false, false) => MergeHunkKind::Equal,
        };

        hunks.push(MergeHunk {
            kind,
            base_start: cluster_start,
            base_end: cluster_end,
            ours_start: ours_pos,
            ours_end,
            theirs_start: theirs_pos,
            theirs_end,
        });

        base_pos = cluster_end;
        ours_pos = ours_end;
        theirs_pos = theirs_end;
    }

    // Trailing Equal region
    if base_pos < base_len || ours_pos < ours_len || theirs_pos < theirs_len {
        hunks.push(MergeHunk {
            kind: MergeHunkKind::Equal,
            base_start: base_pos,
            base_end: base_len,
            ours_start: ours_pos,
            ours_end: ours_len,
            theirs_start: theirs_pos,
            theirs_end: theirs_len,
        });
    }

    MergeOutput { hunks }
}

fn only_changes(ops: &[DiffOp]) -> Vec<DiffOp> {
    ops.iter().copied().filter(|op| op.kind != DiffOpKind::Equal).collect()
}

/// Maps `[cluster_start, cluster_end)` onto the target side offset using the cluster's
/// delta (`sum(new_count - old_count)`).
fn compute_mapped_end(cluster_ops: &[DiffOp], cluster_start: usize, cluster_end: usize, side_start: usize) -> usize {
    let mut delta: isize = 0;
    for op in cluster_ops {
        let old_count = op.old_end.saturating_sub(op.old_start) as isize;
        let new_count = op.new_end.saturating_sub(op.new_start) as isize;
        delta += new_count - old_count;
    }
    let cluster_len = cluster_end.saturating_sub(cluster_start) as isize;
    (side_start as isize + cluster_len + delta).max(side_start as isize) as usize
}

fn slices_equal(a: &[String], b: &[String], ignore_ws: bool) -> bool {
    if a.len() != b.len() {
        return false;
    }

    if !ignore_ws {
        return a == b;
    }

    a.iter().zip(b.iter()).all(|(x, y)| {
        let mut ix = x.split_whitespace();
        let mut iy = y.split_whitespace();
        loop {
            match (ix.next(), iy.next()) {
                (Some(a), Some(b)) if a == b => continue,
                (None, None) => return true,
                _ => return false,
            }
        }
    })
}

fn rope_lines(rope: &Rope) -> Vec<String> {
    if rope.byte_len() == 0 {
        return Vec::new();
    }
    let mut out = Vec::new();
    for line in rope.raw_lines() {
        let mut s = line.to_string();
        if s.ends_with('\n') {
            s.pop();
        }
        if s.ends_with('\r') {
            s.pop();
        }
        out.push(s);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clean_non_overlapping_auto_merge() {
        let base = Rope::from("a\nb\nc\nd\ne\n");
        let ours = Rope::from("A\nb\nc\nd\ne\n");
        let theirs = Rope::from("a\nb\nc\nd\nE\n");
        let out = merge3_ropes(&base, &ours, &theirs, false);
        assert!(out.hunks.iter().all(|h| h.kind != MergeHunkKind::Conflict));
        assert!(out.hunks.iter().any(|h| h.kind == MergeHunkKind::OursOnly));
        assert!(out.hunks.iter().any(|h| h.kind == MergeHunkKind::TheirsOnly));
    }

    #[test]
    fn identical_change_in_both_sides_is_both_same_not_conflict() {
        let base = Rope::from("a\nb\nc\n");
        let ours = Rope::from("a\nB\nc\n");
        let theirs = Rope::from("a\nB\nc\n");
        let out = merge3_ropes(&base, &ours, &theirs, false);
        assert!(out.hunks.iter().all(|h| h.kind != MergeHunkKind::Conflict));
        assert!(out.hunks.iter().any(|h| h.kind == MergeHunkKind::BothSame));
    }

    #[test]
    fn divergent_edit_on_same_line_is_conflict() {
        let base = Rope::from("a\nb\nc\n");
        let ours = Rope::from("a\nOURS\nc\n");
        let theirs = Rope::from("a\nTHEIRS\nc\n");
        let out = merge3_ropes(&base, &ours, &theirs, false);
        let conflicts: Vec<_> = out.hunks.iter().filter(|h| h.kind == MergeHunkKind::Conflict).collect();
        assert_eq!(conflicts.len(), 1);
        assert_eq!(conflicts[0].base_start, 1);
        assert_eq!(conflicts[0].base_end, 2);
        assert_eq!(conflicts[0].ours_start, 1);
        assert_eq!(conflicts[0].ours_end, 2);
        assert_eq!(conflicts[0].theirs_start, 1);
        assert_eq!(conflicts[0].theirs_end, 2);
    }

    #[test]
    fn insert_insert_at_same_position_is_conflict() {
        let base = Rope::from("a\nc\n");
        let ours = Rope::from("a\nours_ins\nc\n");
        let theirs = Rope::from("a\ntheirs_ins\nc\n");
        let out = merge3_ropes(&base, &ours, &theirs, false);
        assert_eq!(out.hunks.iter().filter(|h| h.kind == MergeHunkKind::Conflict).count(), 1);
    }

    #[test]
    fn delete_vs_modify_is_conflict() {
        let base = Rope::from("a\nb\nc\n");
        let ours = Rope::from("a\nc\n");
        let theirs = Rope::from("a\nB_MOD\nc\n");
        let out = merge3_ropes(&base, &ours, &theirs, false);
        let conflicts: Vec<_> = out.hunks.iter().filter(|h| h.kind == MergeHunkKind::Conflict).collect();
        assert_eq!(conflicts.len(), 1);
        assert_eq!(conflicts[0].ours_start, 1);
        assert_eq!(conflicts[0].ours_end, 1);
        assert_eq!(conflicts[0].theirs_start, 1);
        assert_eq!(conflicts[0].theirs_end, 2);
    }

    #[test]
    fn ignore_whitespace_resolves_spacing_conflict() {
        let base = Rope::from("let x = 1;\n");
        let ours = Rope::from("let  x  = 2;\n");
        let theirs = Rope::from("let x = 2;\n");
        assert_eq!(
            merge3_ropes(&base, &ours, &theirs, false)
                .hunks
                .iter()
                .filter(|h| h.kind == MergeHunkKind::Conflict)
                .count(),
            1
        );
        assert_eq!(
            merge3_ropes(&base, &ours, &theirs, true)
                .hunks
                .iter()
                .filter(|h| h.kind == MergeHunkKind::Conflict)
                .count(),
            0
        );
    }

    #[test]
    fn empty_base_with_different_sides_conflicts() {
        let base = Rope::from("");
        let ours = Rope::from("hello\n");
        let theirs = Rope::from("world\n");
        let out = merge3_ropes(&base, &ours, &theirs, false);
        assert_eq!(out.hunks.iter().filter(|h| h.kind == MergeHunkKind::Conflict).count(), 1);
    }
}
