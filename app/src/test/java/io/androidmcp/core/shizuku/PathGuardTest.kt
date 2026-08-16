package io.androidmcp.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PathGuardTest {

    @Test
    fun `resolve accepts allowed absolute path`() {
        assertEquals("/sdcard/a.txt", PathGuard.resolve("/sdcard/a.txt"))
    }

    @Test
    fun `resolve rejects parent traversal`() {
        assertNull(PathGuard.resolve("../etc/passwd"))
        assertNull(PathGuard.resolve("/sdcard/../etc"))
    }

    @Test
    fun `resolve rejects prefix boundary lookalike`() {
        assertNull(PathGuard.resolve("/sdcard2/x"))
    }

    @Test
    fun `resolve normalizes duplicate slashes and dots`() {
        assertEquals("/sdcard/x", PathGuard.resolve("//sdcard//x"))
        assertEquals("/sdcard/a", PathGuard.resolve("/sdcard/./a"))
    }

    @Test
    fun `resolve rejects blank null relative and nul`() {
        assertNull(PathGuard.resolve(""))
        assertNull(PathGuard.resolve("   "))
        assertNull(PathGuard.resolve("relative/path"))
        assertNull(PathGuard.resolve("sdcard/a.txt"))
    }

    @Test
    fun `resolve folds dotdot that stays inside prefix`() {
        assertEquals(
            "/storage/emulated/0/a.txt",
            PathGuard.resolve("/storage/emulated/0/Documents/../a.txt"),
        )
        assertEquals("/data/local/tmp", PathGuard.resolve("/data/local/tmp/"))
    }

    @Test
    fun `resolve folds dotdot that escapes prefix is rejected`() {
        assertNull(PathGuard.resolve("/sdcard/../../etc/passwd"))
    }

    @Test
    fun `assertSafeShellToken rejects shell metacharacters`() {
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a'b") }
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a;rm") }
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a\nb") }
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a\$b") }
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a`b`") }
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a|b") }
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("a&b") }
    }

    @Test
    fun `assertSafeShellToken rejects empty`() {
        assertThrows(IllegalArgumentException::class.java) { PathGuard.assertSafeShellToken("") }
    }

    @Test
    fun `assertSafeShellToken accepts plain path`() {
        PathGuard.assertSafeShellToken("/data/local/tmp/test file.txt")
    }
}
