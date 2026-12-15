package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private fun f(path: String, size: Long = 1_000_000_000, sha: String = "sha-$path") = RemoteFile(path, size, sha)

    @Test fun parsesHuggingFaceTreeWithOfficialSha() {
        val json = """[{"type":"file","oid":"5913a9","size":4063,"path":"README.md"},
            {"type":"file","oid":"6dc451","size":613722264,"lfs":{"oid":"c5f39b4191926786","size":613722264,"pointerSize":134},"path":"Qwen3-0.6B.litertlm"}]"""
        assertEquals(listOf(RemoteFile("Qwen3-0.6B.litertlm", 613722264, "c5f39b4191926786")), parseHfTree(json))
        assertTrue(parseHfTree("not json").isEmpty())
    }

    @Test fun huggingFaceListingSkipsGatedAndPrivate() {
        val json = """[{"id":"litert-community/Gemma3-1B-IT","downloads":458,"pipeline_tag":"text-generation","tags":["litert-lm"],"gated":false,"private":false},
            {"id":"litert-community/Secret","downloads":1,"gated":"manual","private":false},
            {"id":"litert-community/Hidden","downloads":1,"private":true}]"""
        val hits = parseHfModels(json)
        assertEquals(listOf("Gemma3-1B-IT"), hits.map { it.name })
        assertTrue("text-generation" in hits[0].signals)
    }

    @Test fun parsesModelScopeListingAndSearch() {
        val files = """{"Code":200,"Data":{"Files":[{"Path":"Qwen3-0.6B.litertlm","Revision":"1a2","Sha256":"c5f39b","Size":613722264,"Type":"blob"},
            {"Path":"sub","Type":"tree","Size":0,"Sha256":""}]}}"""
        assertEquals(listOf(RemoteFile("Qwen3-0.6B.litertlm", 613722264, "c5f39b")), parseModelScopeFiles(files))
        val search = """{"Code":200,"Data":{"Model":{"Models":[{"Path":"OpenBMB","Name":"MiniCPM5-15B-A2.5B-LiteRT","Downloads":9,"Tags":["litert-lm"]}]}}}"""
        val (org, hit) = parseModelScopeSearch(search).single()
        assertEquals("OpenBMB", org); assertEquals("MiniCPM5-15B-A2.5B-LiteRT", hit.name)
    }

    @Test fun mirrorOnlyWhenIdentical() {
        val original = f("m.litertlm", 10, "abc")
        assertTrue(mirrorMatches(original, listOf(f("m.litertlm", 10, "ABC"))))
        assertFalse(mirrorMatches(original, listOf(f("m.litertlm", 10, "other"))))   // otra versión
        assertFalse(mirrorMatches(original, listOf(f("m.litertlm", 11, "abc"))))
        assertFalse(mirrorMatches(original, emptyList()))
    }

    @Test fun onlyTrustedVendorsPass() {
        listOf("Gemma3-1B-IT", "Qwen3.5-0.8B", "Phi-4-mini-instruct", "LFM2.5-1.2B-Instruct", "SmolLM3-3B", "DeepSeek-R1-Distill-Qwen-1.5B")
            .forEach { assertTrue(it, trustedRepo(it)) }
        listOf("Ornith-1.5-9B", "Spark-X2.5-4B", "Qwen3.5-4B-3D-Coder", "Gemma4_E2B_Nepali_demo", "VibeThinker-3B", "LFM2-2.6B-Exp", "Nanbeige4.1-3B")
            .forEach { assertFalse(it, trustedRepo(it)) }
    }

    @Test fun picksGenericInt4File() {
        val files = listOf(f("LFM2-700M_int8.litertlm", 810), f("LFM2-700M_int4.litertlm", 480),
            f("LFM2-700M_int4_gpu_composite_v0190.litertlm", 470), f("LFM2-700M_int4_v0200.litertlm", 481), f("README.md", 1))
        assertEquals("LFM2-700M_int4.litertlm", pickFile(files)?.path)
        assertEquals("gemma-4-E2B-it.litertlm", pickFile(listOf(f("gemma-4-E2B-it-gpu.litertlm"),
            f("gemma-4-E2B-it.litertlm"), f("gemma-4-E2B-it_Google_Tensor_G5.litertlm"), f("gemma-4-E2B-it-web.litertlm")))?.path)
        assertEquals("sparse_int4/minicpm5-sparse_int4.litertlm", pickFile(listOf(f("sparse_int4/model.tflite"),
            f("sparse_int4/minicpm5-sparse_int4.litertlm", 7), f("sparse_int8/minicpm5-sparse_int8.litertlm", 15)))?.path)
        assertNull(pickFile(listOf(f("model.tflite"), f("experimental/x.litertlm"))))
        assertNull(pickFile(listOf(f("../model.litertlm"), f("/model.litertlm"), f("nested/../model.litertlm"))))
    }

    @Test fun readsParamsFromName() {
        assertEquals(0.8, paramsB("Qwen3.5-0.8B")!!, 1e-9)
        assertEquals(0.35, paramsB("LFM2.5-350M")!!, 1e-9)
        assertNull(paramsB("VibeThinker"))
    }

    @Test fun discoveredModelGetsCapabilitiesTierAndRam() {
        val m = discovered("Qwen2.5-Coder-1.5B-Instruct", f("x_int4.litertlm", 1_120_000_000), 52, "text-generation")
        assertEquals("lc-Qwen2.5-Coder-1.5B-Instruct", m.id)
        assertEquals(2, m.tier)
        assertTrue("💻 Programar" in m.tags)
        assertTrue(!m.curated && !m.tools && !m.vision && !m.audio)
        assertEquals(1.12 * 1.6 + 1.2, m.minRamGb, 1e-6)
        assertEquals("https://huggingface.co/litert-community/Qwen2.5-Coder-1.5B-Instruct/resolve/main/x_int4.litertlm?download=true", m.url)
        val omni = discovered("LFM3-Omni-2B-LiteRT", f("o.litertlm", 2_700_000_000), 50, "any-to-any multimodal speech")
        assertTrue(omni.vision && omni.audio && omni.skillsCount == 3)
        assertEquals(Fit.HEAVY, fit(discovered("Qwen3-14B", f("q.litertlm", 8_660_000_000), 1), 8.0))
    }

    @Test fun mirrorsAreTriedAfterOriginal() {
        val m = MODELS.first().copy(mirrors = listOf(MSAI, MS))
        assertEquals(listOf("$MSAI/models/${m.repo}/resolve/master/${m.file}", "$MS/models/${m.repo}/resolve/master/${m.file}"), m.mirrorUrls)
        assertTrue(m.url.startsWith(HF))
    }

    @Test fun catalogRequiresDownloadsAndCompatibleHardware() {
        val tested = MODELS.first().copy(downloads = 12)
        val community = discovered("SmolLM2-135M-Instruct", f("model.litertlm", 100_000_000, "a".repeat(64)), 20)
        fun eligible(m: AiModel, ram: Double = 4.0, broken: Boolean = false, arm64: Boolean = true) =
            m.canList(ram, arm64, broken)

        assertTrue(eligible(tested))
        assertFalse(eligible(tested.copy(downloads = 0)))
        assertFalse(eligible(tested.copy(downloads = null)))
        assertFalse(eligible(tested, ram = 2.0))
        assertFalse(eligible(tested, arm64 = false))
        assertFalse(eligible(tested, broken = true))
        assertFalse(eligible(tested.copy(sha256 = "")))
        assertTrue(eligible(community))
        assertFalse(eligible(community.copy(repo = "litert-community/functiongemma-mobile-actions")))
    }

    @Test fun skillsAreLimitedToTheActiveProfileAndModel() {
        val light = MODELS.first()
        val multimodal = MODELS.first { it.vision && it.audio && it.tools }
        val personal = skillsFor(light, professional = false, artReady = false)
        val work = skillsFor(light, professional = true, artReady = false)
        assertTrue(personal.any { it.id == "fix" } && personal.none { it.work || it.tools || it.input == SkillInput.PHOTO })
        assertTrue(work.any { it.id == "email" } && work.none { !it.work || it.id == "excel" })
        assertTrue(skillsFor(multimodal, false, false).map { it.id }.containsAll(listOf("call", "describe", "transcribe")))
        assertTrue(skillsFor(multimodal, true, true).all { it.work })
        assertTrue(skillsFor(null, false, false).isEmpty())
        assertEquals(listOf("art"), skillsFor(null, false, true).map { it.id })
    }

    @Test fun catalogKeepsDistinctUsesAndTwoMeaningfullyDifferentSizes() {
        val light = MODELS.first()
        val nearDuplicate = discovered("SmolLM2-360M-Instruct", f("small.litertlm", 400_000_000), 40)
        val larger = discovered("Qwen3-4B", f("large.litertlm", 2_500_000_000), 30)
        val extra = discovered("Qwen3-8B", f("extra.litertlm", 5_000_000_000), 25)
        val coder = discovered("Qwen2.5-Coder-1.5B", f("coder.litertlm"), 25)
        assertEquals(listOf(light, larger, coder), diversifyModels(listOf(light, nearDuplicate, larger, extra, coder)))
        assertEquals("Para explicar código, proponer ejemplos y revisar errores.", coder.useDescription())
    }

    @Test fun runtimeVersionCheck() {
        assertTrue(runtimeOk("0.20.0")); assertTrue(runtimeOk("0.20.1")); assertTrue(runtimeOk(""))
        assertFalse(runtimeOk("0.21.0")); assertFalse(runtimeOk("1.0"))
    }

    @Test fun waNumberAddsCountryCode() {
        assertEquals("34600111222", waNumber("600 111 222", "es"))
        assertEquals("34600111222", waNumber("+34 600 11 12 22", "mx"))
        assertEquals("34600111222", waNumber("0034600111222", "es"))
        assertEquals("447700900123", waNumber("07700 900123", "gb"))
        assertNull(waNumber("600111222", "zz"))
        assertNull(waNumber("sin número", "es"))
    }

    @Test fun toolsQueueCardsInsteadOfActing() {
        val t = PhoneTools()
        assertTrue(t.callContact("Mamá").startsWith("Tarjeta preparada"))
        t.sendWhatsApp("Juan", "Llego en 10 minutos")
        assertTrue(t.setAlarm(25, 0, "x").startsWith("Error"))
        val cards = t.drain()
        assertEquals(listOf("call", "whatsapp"), cards.map { it.kind })
        assertEquals("WhatsApp a Juan", cards[1].title)
        assertTrue(t.drain().isEmpty())
    }

    @Test fun wavHeaderDescribes16kMono() {
        val h = wavHeader(32000, 16000)
        assertEquals("RIFF", String(h, 0, 4)); assertEquals("WAVE", String(h, 8, 4)); assertEquals("data", String(h, 36, 4))
        assertEquals(32000, java.nio.ByteBuffer.wrap(h, 40, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int)
    }

    @Test fun orphanFilesSkipsReferencedAndRecent() {
        val dir = java.nio.file.Files.createTempDirectory("kylqex").toFile()
        val old = System.currentTimeMillis() - 2 * 86_400_000L
        val used = java.io.File(dir, "a.png").apply { writeText("x"); setLastModified(old) }
        val orphan = java.io.File(dir, "b.png").apply { writeText("x"); setLastModified(old) }
        val fresh = java.io.File(dir, "c.png").apply { writeText("x") }
        assertEquals(listOf(orphan), orphanFiles(listOf(used, orphan, fresh), setOf(used.path)))
    }

    @Test fun parsesNewerRelease() {
        val apk = "https://github.com/xilefvm/ANDROID/releases/download/v3/Kylqex.apk"
        fun rel(tag: String, asset: String = "Kylqex.apk", url: String = apk) =
            """{"tag_name":"$tag","assets":[{"name":"notes.txt","browser_download_url":"https://github.com/x"},{"name":"$asset","browser_download_url":"$url"}]}"""
        assertEquals(3 to apk, newerRelease(rel("v3"), 2))
        assertNull(newerRelease(rel("v2"), 2))
        assertNull(newerRelease(rel("v3", asset = "other.apk"), 2))
        assertNull(newerRelease(rel("v3", url = "https://github.com/other/ANDROID/releases/download/v3/Kylqex.apk"), 2))
        assertNull(newerRelease(rel("v4"), 2))
        assertNull(newerRelease("{}", 2))
    }

    @Test fun skillsFilteredByModel() {
        val (qwen, qwen25, e2b) = MODELS
        val call = SKILLS.first { it.id == "call" }
        val photo = SKILLS.first { it.id == "describe" }
        val audio = SKILLS.first { it.id == "transcribe" }
        val excel = SKILLS.first { it.id == "excel" }
        assertFalse(canRun(call, qwen)); assertTrue(canRun(call, e2b))
        assertFalse(canRun(photo, qwen25)); assertTrue(canRun(photo, e2b))
        assertFalse(canRun(audio, qwen)); assertTrue(canRun(audio, e2b))
        assertFalse(canRun(excel, qwen)); assertTrue(canRun(excel, qwen25))
        assertTrue(SKILLS.size >= 40)
        assertEquals(SKILLS.size, SKILLS.map { it.id }.toSet().size)
        assertTrue(SKILLS.count { it.work } >= 15)
    }

    @Test fun systemPromptIncludesProfile() {
        val work = DEFAULT_PROFILES[1].copy(about = "Soy jefa de obra")
        val p = systemPrompt("Eres Kylqex.", work, tools = false)
        assertTrue(p.startsWith("Eres Kylqex.") && "Soy jefa de obra" in p && "Tono profesional" in p && TOOLS_HINT !in p)
        val plain = systemPrompt("Eres Kylqex.", DEFAULT_PROFILES[0], tools = true)
        assertFalse("Sobre el usuario" in plain); assertTrue(TOOLS_HINT in plain)
    }

    @Test fun chatsGroupedByDay() {
        val today = java.time.LocalDate.of(2026, 12, 15)
        fun at(d: java.time.LocalDate) = d.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("Hoy", dayGroup(at(today), today))
        assertEquals("Ayer", dayGroup(at(today.minusDays(1)), today))
        assertEquals("Esta semana", dayGroup(at(today.minusDays(4)), today))
        assertEquals("Antes", dayGroup(at(today.minusDays(30)), today))
    }
}
