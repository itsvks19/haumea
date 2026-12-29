package com.itsvks.haumea.demo

internal object LargeDiffSample {

    data class Pair(
        val original: String,
        val modified: String,
        val blockCount: Int,
    )

    fun generate(blockCount: Int = 250): Pair {
        val oldSb = StringBuilder(blockCount * 760)
        val newSb = StringBuilder(blockCount * 780)

        oldSb.append("//! Generated large Rust benchmark fixture (HEAD).\n")
        newSb.append("//! Generated large Rust benchmark fixture (Working).\n")
        oldSb.append("use std::collections::HashMap;\n\n")
        newSb.append("use std::collections::HashMap;\nuse std::time::Instant;\n\n")

        for (i in 0 until blockCount) {
            val name = "pipeline_stage_$i"
            val oldBlock = buildString {
                append("/// Executes compute stage ").append(i).append(" over input samples.\n")
                append("pub struct StageConfig").append(i).append(" {\n")
                append("    pub scale: i32,\n")
                append("    pub bias: i32,\n")
                append("    pub threshold: i32,\n")
                append("    pub enabled: bool,\n")
                append("}\n\n")
                append("pub fn ").append(name).append("(input: &[i32], cfg: &StageConfig").append(i)
                append(") -> i32 {\n")
                append("    if !cfg.enabled || input.is_empty() {\n")
                append("        return 0;\n")
                append("    }\n")
                append("    let mut acc: i32 = cfg.bias;\n")
                append("    for (idx, &value) in input.iter().enumerate() {\n")
                append("        let weighted = value.wrapping_mul(cfg.scale) + idx as i32;\n")
                append("        if weighted > cfg.threshold {\n")
                append("            acc = acc.wrapping_add(weighted);\n")
                append("        }\n")
                append("    }\n")
                append("    acc\n")
                append("}\n\n")
            }

            oldSb.append(oldBlock)

            when {
                i % 10 == 4 -> {
                    newSb.append("/// Executes optimized compute stage ").append(i).append(" with checked math.\n")
                    newSb.append("pub struct StageConfig").append(i).append(" {\n")
                    newSb.append("    pub scale: i64,\n")
                    newSb.append("    pub bias: i64,\n")
                    newSb.append("    pub threshold: i64,\n")
                    newSb.append("    pub enabled: bool,\n")
                    newSb.append("}\n\n")
                    newSb.append("pub fn ").append(name).append("(input: &[i32], cfg: &StageConfig").append(i)
                    newSb.append(") -> i64 {\n")
                    newSb.append("    if !cfg.enabled || input.is_empty() {\n")
                    newSb.append("        return 0;\n")
                    newSb.append("    }\n")
                    newSb.append("    let mut acc: i64 = cfg.bias;\n")
                    newSb.append("    for (idx, &value) in input.iter().enumerate() {\n")
                    newSb.append("        let weighted = (value as i64).saturating_mul(cfg.scale) + idx as i64;\n")
                    newSb.append("        if weighted >= cfg.threshold {\n")
                    newSb.append("            acc = acc.saturating_add(weighted);\n")
                    newSb.append("        }\n")
                    newSb.append("    }\n")
                    newSb.append("    acc\n")
                    newSb.append("}\n\n")
                }

                i % 25 == 12 -> {
                    newSb.append(oldBlock)
                    newSb.append("pub fn ").append(name).append("_timed(input: &[i32], cfg: &StageConfig").append(i)
                    newSb.append(") -> (i32, u128) {\n")
                    newSb.append("    let started = Instant::now();\n")
                    newSb.append("    let result = ").append(name).append("(input, cfg);\n")
                    newSb.append("    (result, started.elapsed().as_micros())\n")
                    newSb.append("}\n\n")
                }

                i % 50 == 35 -> {
                    newSb.append("// Removed deprecated ").append(name).append("\n\n")
                }

                else -> newSb.append(oldBlock)
            }
        }

        oldSb.append("pub fn stage_names() -> Vec<&'static str> {\n    vec![\n")
        newSb.append("pub fn stage_names() -> Vec<&'static str> {\n    vec![\n")
        for (i in 0 until blockCount) {
            if (i % 50 != 35) {
                newSb.append("        \"pipeline_stage_").append(i).append("\",\n")
            }
            oldSb.append("        \"pipeline_stage_").append(i).append("\",\n")
        }
        oldSb.append("    ]\n}\n")
        newSb.append("    ]\n}\n")

        return Pair(
            original = oldSb.toString(),
            modified = newSb.toString(),
            blockCount = blockCount,
        )
    }
}
