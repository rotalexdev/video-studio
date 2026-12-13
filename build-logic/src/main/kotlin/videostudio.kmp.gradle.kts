plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
}

// Target definitions stay in each module: they genuinely differ
// (browser/executable/Android library subsets). This convention
// only centralizes applying the multiplatform plugin itself.
