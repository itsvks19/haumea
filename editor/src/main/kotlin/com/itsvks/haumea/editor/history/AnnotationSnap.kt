package com.itsvks.haumea.editor.history

import android.util.SparseArray
import com.itsvks.haumea.language.CodeLens
import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.fold.FoldRange
import com.itsvks.haumea.style.gutter.GutterMarker

internal class AnnotationSnap(
    val diagnostics: SparseArray<ArrayList<Diagnostic>>?,
    val allDiagnostics: List<Diagnostic>,
    val gutterMarkers: SparseArray<ArrayList<GutterMarker>>?,
    val codeLenses: SparseArray<ArrayList<CodeLens>>?,
    val folds: SparseArray<FoldRange>?,
    val collapsedStarts: Set<Int>?,
    val useLspFolds: Boolean,
)
