package com.eth3rain.customtailoring.domain

/**
 * 照片去重的规则。同一张照片每导入一次都会另存为新文件，路径永远不同，
 * 所以按内容摘要判断是不是同一张。
 */
object PhotoDeduper {

    /** 一张导入好的照片和它的内容摘要。 */
    data class Candidate(val path: String, val digest: String)

    data class Result(
        /** 真正新增的照片，保持导入顺序。 */
        val added: List<String>,

        /** 和已有照片重复、或和本批里靠前的照片重复而被跳过的。 */
        val duplicates: List<String>,
    )

    /**
     * 从本批导入的照片里挑出真正的增量：和记录里已有的照片重复的不要，本批里相互重复的只留第一张。
     *
     * @param existingDigests 记录里已有照片的内容摘要
     * @param candidates 本批导入的照片，按导入顺序
     */
    fun pickNew(existingDigests: Collection<String>, candidates: List<Candidate>): Result {
        val seen = existingDigests.toMutableSet()
        val added = mutableListOf<String>()
        val duplicates = mutableListOf<String>()
        for (candidate in candidates) {
            if (seen.add(candidate.digest)) added += candidate.path else duplicates += candidate.path
        }
        return Result(added = added, duplicates = duplicates)
    }
}
