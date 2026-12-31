package com.yzq.bsdiff

/**
 * 合并补丁的配置项。
 *
 * @property verifyEmbeddedChecksum 是否校验 `XBSDIF20` 头内嵌的旧文件指纹与目标文件 SHA-256。
 * @property expectedOldSha256 可选，合并前强制校验旧文件完整 SHA-256（大小写不敏感）。
 * @property expectedNewSha256 可选，合并后强制校验目标文件完整 SHA-256（大小写不敏感）。
 * @property atomicWrite 是否先写入同目录临时文件，全部校验通过后再原子覆盖目标路径。
 */
public data class PatchOptions(
    public val verifyEmbeddedChecksum: Boolean = true,
    public val expectedOldSha256: String? = null,
    public val expectedNewSha256: String? = null,
    public val atomicWrite: Boolean = true,
)
