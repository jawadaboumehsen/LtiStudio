package io.ltirom.tooling.core

import java.io.File
import java.nio.file.Path
import java.util.jar.JarFile

data class SignApkInvocation(
    val publicKey: File,
    val privateKey: File,
    val inputArchive: File,
    val outputArchive: File
)

object SignedArchiveValidator {
    fun validateInvocation(invocation: SignApkInvocation) {
        requireRegular(invocation.publicKey, "public key")
        requireRegular(invocation.privateKey, "private key")
        requireRegular(invocation.inputArchive, "input archive")
        requireDistinct(invocation.inputArchive, invocation.outputArchive)
    }

    fun validateSignApkArguments(args: List<String>) {
        val offset = if (args.firstOrNull() == "-w") 1 else 0
        require(args.size >= offset + 4) {
            "SignApk requires public key, private key, input, and output arguments"
        }
        validateInvocation(
            SignApkInvocation(
                File(args[offset]),
                File(args[offset + 1]),
                File(args[offset + 2]),
                File(args[offset + 3]),
            ),
        )
    }

    /**
     * Reads every signed entry so JarFile performs certificate verification.
     * This rejects unsigned archives and archives whose signer chain cannot be
     * validated by the current JVM trust implementation.
     */
    fun verifySignedArchive(archive: File) {
        requireRegular(archive, "signed archive")
        JarFile(archive, true).use { jar ->
            var signedEntries = 0
            val entries = jar.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                jar.getInputStream(entry).use { input -> input.copyTo(java.io.OutputStream.nullOutputStream()) }
                require(!entry.certificates.isNullOrEmpty()) { "Archive entry is unsigned: ${entry.name}" }
                signedEntries++
            }
            require(signedEntries > 0) { "Archive contains no verifiable signed entries: $archive" }
        }
    }

    private fun requireRegular(file: File, label: String) {
        require(file.isFile) { "$label is not a regular file: $file" }
    }

    private fun requireDistinct(input: File, output: File) {
        val inputPath: Path = input.toPath().toAbsolutePath().normalize()
        val outputPath: Path = output.toPath().toAbsolutePath().normalize()
        require(inputPath != outputPath) { "SignApk input and output archives must be different paths" }
    }
}
