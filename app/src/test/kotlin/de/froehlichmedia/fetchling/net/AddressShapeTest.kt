// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class AddressShapeTest
{
    private fun check(expected: Boolean, path: String, offset: Long = 0) =
        assertEquals(path, expected, AddressShape.isUnusual("https://host.example$path".toHttpUrl(), offset))
    
    private fun a(count: Int) = "a".repeat(count)
    
    @Test
    fun acceptsRealAddresses()
    {
        listOf(
            "https://raw.githubusercontent.com/m-froehlich/adaptkey/2ef1d485eb39ebc03e90d59a0f564f9ba94cb3cc/language-packs/adaptkey-lang-de.zip",
            "https://huggingface.co/mradermacher/Qwen3-0.6B-Base-GGUF/resolve/b8b11a6dbbb14c739e25018f3f77abac860c28f4/Qwen3-0.6B-Base.Q4_K_M.gguf",
            "https://github.com/ggml-org/llama.cpp/releases/download/b13852/cudart-llama-b13852-bin-ubuntu-cuda-12.8-x64.tar.gz",
            "https://files.pythonhosted.org/packages/78/27/564db76a19b0f7f3f425c082753c76ddfae7f65ffc120ebd5b4f29f79bb7/numpy-2.6.0-cp312-cp312-macosx_10_13_x86_64.whl",
            "https://f-droid.org/repo/org.fdroid.fdroid_2001001.apk",
            "https://host.example/download?id=1234",
            "https://host.example/",
            "https://host.example"
        ).forEach { assertEquals(it, false, AddressShape.isUnusual(it.toHttpUrl(), 0)) }
    }
    
    @Test
    fun limitsTheFileName()
    {
        check(false, "/" + a(100))
        check(true, "/" + a(101))
    }
    
    @Test
    fun allowsOneLongDirectory()
    {
        check(false, "/${a(32)}/${a(32)}/f")
        check(false, "/${a(64)}/${a(32)}/f")
        check(false, "/${a(32)}/${a(64)}/f")
        check(true, "/${a(65)}/f")
        check(true, "/${a(33)}/${a(33)}/f")
        check(true, "/${a(33)}/${a(33)}/")
    }
    
    @Test
    fun limitsTheWholePath()
    {
        check(false, "/${a(32)}".repeat(4) + "/" + a(27))
        check(true, "/${a(32)}".repeat(4) + "/" + a(28))
        check(false, "/a".repeat(80))
        check(true, "/a".repeat(80) + "/")
        check(true, "/".repeat(161))
    }
    
    @Test
    fun limitsTheQueryWithItsSeparators()
    {
        check(false, "/f?a=" + a(30))
        check(true, "/f?a=" + a(31))
        check(false, "/f?")
        check(true, "/f?" + "&=".repeat(17))
    }
    
    @Test
    fun measuresWhatIsSent()
    {
        check(false, "/" + "\u00f6".repeat(16))
        check(true, "/" + "\u00f6".repeat(17))
        check(true, "/f?" + "\u6f22".repeat(4))
    }
    
    @Test
    fun limitsTheOffset()
    {
        check(false, "/f", 100_000_000_000)
        check(true, "/f", 100_000_000_001)
        check(true, "/f", Long.MAX_VALUE)
    }
}
