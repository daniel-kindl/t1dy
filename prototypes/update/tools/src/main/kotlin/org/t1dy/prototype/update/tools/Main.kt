package org.t1dy.prototype.update.tools

import org.t1dy.prototype.update.Check
import org.t1dy.prototype.update.Download
import org.t1dy.prototype.update.Signatures
import org.t1dy.prototype.update.UpdateClient
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.system.exitProcess

private const val USAGE = """usage: update-tools <command>
  keygen DIR                       write private.b64 (mode 600) and public.b64; refuses to overwrite
  publish --root R --tag T --apk A --key PRIVATE.b64 --package P --version-code N --version-name V
                                   write R/T/: the APK, manifest.json and manifest.json.sig
  serve --root R [--port 8080] [--cut ASSET:BYTES] [--ignore-range]
                                   serve R like a GitHub Release until stopped
  cert APK                         print the SHA-256 of the APK signing certificate
  fetch --manifest URL --key PUBLIC.b64 --package P --installed N --dir D --cert SHA256
                                   the watch path: verify the manifest, download, check the hash
                                   and the signing certificate; exit 0 only for a verified APK"""

fun main(args: Array<String>) {
    val command = args.firstOrNull() ?: fail(USAGE)
    val options = Options(args.drop(1))
    when (command) {
        "keygen" -> keygen(Path.of(options.positional()))
        "publish" -> publish(options)
        "serve" -> serve(options)
        "cert" -> when (val result = ApkCertificate.read(Path.of(options.positional()))) {
            is ApkCertificate.Result.Verified -> println(result.certSha256)
            is ApkCertificate.Result.Invalid -> fail("invalid: ${result.reason}")
        }
        "fetch" -> fetch(options)
        else -> fail(USAGE)
    }
}

private fun keygen(dir: Path) {
    Files.createDirectories(dir)
    val privateFile = dir.resolve("private.b64")
    if (Files.exists(privateFile)) fail("$privateFile exists; not overwritten")
    val keys = Signatures.generate()
    Files.createFile(privateFile, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
    Files.writeString(privateFile, Signatures.encode(keys.private))
    Files.writeString(dir.resolve("public.b64"), Signatures.encode(keys.public))
    println("wrote $privateFile and ${dir.resolve("public.b64")}")
}

private fun publish(options: Options) {
    val apk = Path.of(options.required("apk"))
    val cert = when (val result = ApkCertificate.read(apk)) {
        is ApkCertificate.Result.Verified -> result.certSha256
        is ApkCertificate.Result.Invalid -> fail("$apk: ${result.reason}")
    }
    val manifest = Release.publish(
        root = Path.of(options.required("root")),
        tag = options.required("tag"),
        apk = apk,
        key = Signatures.privateKey(Files.readString(Path.of(options.required("key")))),
        packageName = options.required("package"),
        versionCode = options.required("version-code").toLong(),
        versionName = options.required("version-name"),
        certSha256 = cert,
    )
    println(String(manifest.toJson()))
}

private fun serve(options: Options) {
    val cuts = options.all("cut").associate { spec ->
        val (asset, bytes) = spec.split(":", limit = 2).also { if (it.size != 2) fail("--cut needs ASSET:BYTES") }
        asset to bytes.toLong()
    }
    val server = ReleaseServer(
        root = Path.of(options.required("root")).toAbsolutePath().normalize(),
        port = options.value("port")?.toInt() ?: DEFAULT_PORT,
        cutOnce = cuts,
        ignoreRange = options.flag("ignore-range"),
        log = { println(it) },
    )
    println("serving on port ${server.port}; manifest of tag T: ${server.manifestUrl("T")}")
    Thread.currentThread().join()
}

private fun fetch(options: Options) {
    val client = UpdateClient(Signatures.publicKey(Files.readString(Path.of(options.required("key")))))
    val check = client.check(URI(options.required("manifest")), options.required("package"), options.required("installed").toLong())
    val available = check as? Check.Available ?: fail("rejected: $check")
    when (val download = client.download(available, Path.of(options.required("dir")))) {
        is Download.Complete -> {
            val expected = options.required("cert")
            when (val cert = ApkCertificate.read(download.apk)) {
                is ApkCertificate.Result.Invalid -> fail("rejected: ${download.apk}: ${cert.reason}")
                is ApkCertificate.Result.Verified -> {
                    if (cert.certSha256 != expected || cert.certSha256 != available.manifest.certSha256) {
                        fail("rejected: certificate ${cert.certSha256}, expected $expected, manifest ${available.manifest.certSha256}")
                    }
                }
            }
            println("verified ${download.apk} version ${available.manifest.versionCode} resumedFrom=${download.resumedFrom}")
        }
        is Download.Interrupted -> fail("interrupted at ${download.bytesOnDisk} bytes: ${download.cause}; run again to resume", code = 3)
        is Download.Rejected -> fail("rejected: $download")
    }
}

private fun fail(message: String, code: Int = 1): Nothing {
    System.err.println(message)
    exitProcess(code)
}

private const val DEFAULT_PORT = 8080

private class Options(private val args: List<String>) {
    fun positional(): String = args.singleOrNull { !it.startsWith("--") } ?: fail(USAGE)

    fun value(name: String): String? = all(name).lastOrNull()

    fun required(name: String): String = value(name) ?: fail("missing --$name\n$USAGE")

    fun flag(name: String): Boolean = "--$name" in args

    fun all(name: String): List<String> = args.indices.filter { args[it] == "--$name" }.mapNotNull { args.getOrNull(it + 1) }
}
