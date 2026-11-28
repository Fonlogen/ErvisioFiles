package it.ervisio.files.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VPathTest {
    @Test fun normalize() {
        assertEquals("/", VPath.normalize(""))
        assertEquals("/a/b", VPath.normalize("a//b/"))
        assertEquals("/a/c", VPath.normalize("/a/b/../c/./"))
        assertEquals("/", VPath.normalize("/../.."))
        assertEquals("/a/b", VPath.normalize("\\a\\b"))
    }

    @Test fun parentAndName() {
        assertEquals("/a", VPath.parent("/a/b"))
        assertEquals("/", VPath.parent("/a"))
        assertEquals("/", VPath.parent("/"))
        assertEquals("b.txt", VPath.name("/a/b.txt"))
    }

    @Test fun within() {
        assertTrue(VPath.isWithin("/a/b", "/a"))
        assertTrue(VPath.isWithin("/a", "/a"))
        assertFalse(VPath.isWithin("/ab", "/a"))
        assertTrue(VPath.isWithin("/x", "/"))
    }

    @Test fun segments() {
        assertEquals(listOf("b" to "/root/b", "c" to "/root/b/c"), VPath.segments("/root/b/c", "/root"))
        assertEquals(emptyList<Pair<String, String>>(), VPath.segments("/root", "/root"))
        assertEquals(listOf("x" to "/x"), VPath.segments("/x", "/"))
    }

    @Test fun uniqueName() {
        assertEquals("a.txt", VPath.uniqueName("a.txt", setOf("b.txt")))
        assertEquals("a (1).txt", VPath.uniqueName("a.txt", setOf("a.txt")))
        assertEquals("a (2).txt", VPath.uniqueName("a.txt", setOf("a.txt", "a (1).txt")))
        assertEquals("folder (1)", VPath.uniqueName("folder", setOf("folder")))
    }

    @Test fun validNames() {
        assertTrue(VPath.isValidName("Foto 2024.jpg"))
        assertFalse(VPath.isValidName(""))
        assertFalse(VPath.isValidName(".."))
        assertFalse(VPath.isValidName("a/b"))
    }
}
