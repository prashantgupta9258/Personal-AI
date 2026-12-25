package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.ConversationContextManager
import com.example.data.ai.LocalEngineRegistry
import com.example.data.chat.ChatPromptBuilder
import com.example.data.chat.ChatTaskKind
import com.example.data.documents.DocumentRetriever
import com.example.data.documents.DocxDocumentParser
import com.example.data.documents.XlsxDocumentParser
import com.example.data.reasoning.ContextResolver
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.ResponseLanguage
import com.example.data.storage.MemoryRetriever
import com.example.data.tools.LocalMathEngine
import com.example.data.tools.LocalReasoningToolkit
import com.example.domain.model.ChatMessage
import com.example.domain.model.DocumentChunk
import com.example.domain.model.DocumentFormat
import com.example.domain.model.DocumentRecord
import com.example.domain.model.MemoryCategory
import com.example.domain.model.MemoryEntry
import com.example.domain.model.MessageRole
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdvancedAssistantCapabilitiesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun writeZip(file: File, entries: Map<String, String>) {
    ZipOutputStream(FileOutputStream(file)).use { zip ->
      entries.forEach { (name, content) ->
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
      }
    }
  }

  @Test
  fun testA_multiTurnContextAndOrdinalAndRetrievalResolution() {
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Explain sorting algorithms in computer science"),
      ChatMessage(
        conversationId = "c1",
        role = MessageRole.ASSISTANT,
        content = "Here are two common sorting algorithms:\n1. **Bubble Sort**: Simple comparison sort.\n2. **Merge Sort**: Divide and conquer O(n log n) sort.",
      ),
    )

    val secondItem = ContextResolver.resolve("Explain the second one", history)
    assertTrue(secondItem.isFollowUp)
    assertTrue(secondItem.activeTopic.contains("Merge Sort"))
    assertTrue(secondItem.resolvedRetrievalQuery.contains("Merge Sort"))

    val ragFollowUp = ContextResolver.resolveRetrievalQuery("What about its disadvantages?", history)
    assertTrue(ragFollowUp.contains("sorting algorithms", ignoreCase = true))

    // Bare comparison without prior listed items asks for clarification
    val ambiguousCompare = QuestionUnderstandingEngine.analyze("Compare both", emptyList())
    assertTrue(ambiguousCompare.needsClarification)
    assertNotNull(ambiguousCompare.clarificationMessage)

    // New bare calculation topic after unrelated chat asks for missing inputs
    val switchedTopic = QuestionUnderstandingEngine.analyze("Calculate speed", history)
    assertTrue(switchedTopic.needsClarification)
    assertTrue(switchedTopic.clarificationMessage!!.contains("distance", ignoreCase = true))
  }

  @Test
  fun testB_localReasoningToolkitAndExpandedUnitsAndStats() {
    // Natural-language statistics
    val avg = LocalMathEngine.solve("find average of 10, 20, 30, 40")
    assertNotNull(avg)
    assertTrue(avg!!.headlineResult.contains("Mean = 25"))

    // Speed, area, energy conversions
    val speed = LocalMathEngine.solve("90 km/h to m/s")
    assertNotNull(speed)
    assertTrue(speed!!.headlineResult.startsWith("25 "))

    val area = LocalMathEngine.solve("10 sqm to sqft")
    assertNotNull(area)
    assertTrue(area!!.headlineResult.contains("107.639"))

    // Date arithmetic, prime check, GCD/LCM, ratio, % change, offline currency guard
    val dateDiff = ChatPromptBuilder.buildVerifiedInstantReply("days between 2025-01-01 and 2025-01-31")
    assertNotNull(dateDiff)
    assertTrue(dateDiff!!.contains("30 day(s)"))

    val badDate = ChatPromptBuilder.buildVerifiedInstantReply("days between 2025-02-30 and 2025-03-05")
    assertNotNull(badDate)
    assertTrue(badDate!!.contains("not a valid calendar date", ignoreCase = true))

    val pctChange = ChatPromptBuilder.buildVerifiedInstantReply("percentage change from 80 to 100")
    assertNotNull(pctChange)
    assertTrue(pctChange!!.contains("25% increase"))

    val lcm = ChatPromptBuilder.buildVerifiedInstantReply("LCM of 12, 18")
    assertNotNull(lcm)
    assertTrue(lcm!!.contains("36"))

    val prime = ChatPromptBuilder.buildVerifiedInstantReply("is 29 prime?")
    assertNotNull(prime)
    assertTrue(prime!!.contains("Yes", ignoreCase = true))

    val composite = ChatPromptBuilder.buildVerifiedInstantReply("91 prime hai kya?")
    assertNotNull(composite)
    assertTrue(composite!!.contains("7"))

    val ratio = LocalReasoningToolkit.trySolveDeterministicQuery("simplify ratio 24:36", ResponseLanguage.ENGLISH)
    assertNotNull(ratio)
    assertTrue(ratio!!.contains("2:3"))

    val currency = ChatPromptBuilder.buildVerifiedInstantReply("100 USD to INR")
    assertNotNull(currency)
    assertTrue(currency!!.contains("exchange rates", ignoreCase = true))

    // Chat code debugging static pre-diagnosis injection
    val debugPlan = ChatPromptBuilder.buildPlan(
      prompt = "Debug this python code:\n```python\ndef add(a, b)\n    return a + b\n```",
      history = emptyList(),
      userTemperature = 0.4f,
      userMaxOutputTokens = 512,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertEquals(ChatTaskKind.CODING, debugPlan.taskKind)
    assertTrue(debugPlan.modelPrompt.contains("missing a trailing colon"))
  }

  @Test
  fun testC_commonSenseContradictionsSyllogismsAndHinglishLocalization() {
    val impossibleDate = ChatPromptBuilder.buildVerifiedInstantReply("What happened on February 30, 2024?")
    assertNotNull(impossibleDate)
    assertTrue(impossibleDate!!.contains("February 30", ignoreCase = true))

    val negSyllogism = ChatPromptBuilder.buildVerifiedInstantReply(
      "No reptiles are warmblooded. Cobra is a reptile. Is Cobra a warmblooded?"
    )
    assertNotNull(negSyllogism)
    assertTrue(negSyllogism!!.startsWith("**No**"))

    val modusPonens = ChatPromptBuilder.buildVerifiedInstantReply(
      "If the fuse blows, the lamp turns off. The fuse blows. What happens?"
    )
    assertNotNull(modusPonens)
    assertTrue(modusPonens!!.contains("the lamp turns off", ignoreCase = true))

    val hinglishHours = ChatPromptBuilder.buildVerifiedInstantReply("ek din me 30 hours in a day ho sakte hain kya?")
    assertNotNull(hinglishHours)
    assertTrue(hinglishHours!!.contains("24 hours"))
  }

  @Test
  fun testD_multiDocumentFairRetrievalAndHardenedXlsxDocxParsers() = runTest {
    val docA = DocumentRecord(
      id = "docA",
      attachmentId = "a",
      fileName = "alpha_cloud.pdf",
      uriString = "file:///a.pdf",
      mimeType = "application/pdf",
      format = DocumentFormat.PDF,
      pageCount = 10,
    )
    val docB = DocumentRecord(
      id = "docB",
      attachmentId = "b",
      fileName = "beta_edge.pdf",
      uriString = "file:///b.pdf",
      mimeType = "application/pdf",
      format = DocumentFormat.PDF,
      pageCount = 2,
    )
    val chunksA = (1..8).map { i ->
      DocumentChunk(
        id = "a$i",
        documentId = "docA",
        pageNumber = i,
        chunkIndex = i - 1,
        sectionTitle = "Section $i",
        content = "Latency performance benchmark optimization latency metrics cluster node $i.",
        tokenEstimate = 60,
      )
    }
    val chunksB = listOf(
      DocumentChunk(
        id = "b1",
        documentId = "docB",
        pageNumber = 1,
        chunkIndex = 0,
        sectionTitle = "Edge Latency",
        content = "Edge latency measured at 12ms locally on mobile CPU.",
        tokenEstimate = 50,
      )
    )

    val retrieval = DocumentRetriever.retrieve(
      query = "latency performance",
      documents = listOf(docA, docB),
      chunksByDocumentId = mapOf("docA" to chunksA, "docB" to chunksB),
      maxContextTokens = 260,
    )
    assertTrue(retrieval.selectedChunks.any { it.documentName == "alpha_cloud.pdf" })
    assertTrue("Doc B must not be starved by bulky Doc A", retrieval.selectedChunks.any { it.documentName == "beta_edge.pdf" })

    // Hardened XLSX parser: ./ prefix in rels + INR / accounting parentheses
    val xlsxFile = File.createTempFile("hard_xlsx_", ".xlsx", context.cacheDir)
    val docxFile = File.createTempFile("hard_docx_", ".docx", context.cacheDir)
    try {
      writeZip(
        xlsxFile,
        mapOf(
          "xl/sharedStrings.xml" to "<sst><si><t>Account</t></si><si><t>Balance</t></si><si><t>Sales</t></si><si><t>Refund</t></si></sst>",
          "xl/workbook.xml" to "<workbook><sheets><sheet name=\"Ledger\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
          "xl/_rels/workbook.xml.rels" to "<Relationships><Relationship Id=\"rId1\" Target=\"./worksheets/sheet1.xml\"/></Relationships>",
          "xl/worksheets/sheet1.xml" to """
            <worksheet><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
              <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2" t="inlineStr"><t>INR 2500</t></c></row>
              <row r="3"><c r="A3" t="s"><v>3</v></c><c r="B3" t="inlineStr"><t>(500)</t></c></row>
            </sheetData></worksheet>
          """.trimIndent(),
        ),
      )
      val xlsxParsed = XlsxDocumentParser().parse(context, xlsxFile, "ledger.xlsx").getOrThrow()
      val xlsxSummary = xlsxParsed.sections.first().content
      assertTrue(xlsxSummary.contains("sum=2000.00"))

      // DOCX with footnotes
      writeZip(
        docxFile,
        mapOf(
          "word/document.xml" to "<w:document><w:body><w:p><w:r><w:t>Main contract clause.</w:t></w:r></w:p></w:body></w:document>",
          "word/footnotes.xml" to "<w:footnotes><w:footnote><w:p><w:r><w:t>See Appendix B for SLA terms.</w:t></w:r></w:p></w:footnote></w:footnotes>",
        ),
      )
      val docxParsed = DocxDocumentParser().parse(context, docxFile, "contract.docx").getOrThrow()
      assertTrue(docxParsed.sections.any { it.content.contains("Appendix B for SLA terms") })
    } finally {
      xlsxFile.delete()
      docxFile.delete()
    }
  }

  @Test
  fun testF_hybridMemoryRetrieverAndModelGuard() {
    val entries = listOf(
      MemoryEntry(id = "m1", title = "Tone", content = "Use concise bullet points", category = MemoryCategory.PREFERENCE),
      MemoryEntry(id = "m2", title = "Salary", content = "Monthly compensation package is 85000", category = MemoryCategory.FACT),
      MemoryEntry(id = "m3", title = "Garden", content = "Tomatoes grow well in sunlight", category = MemoryCategory.FACT),
    )

    val selected = MemoryRetriever.selectRelevant(entries, "What is my wage package?")
    assertTrue("Preference must always be preserved", selected.any { it.id == "m1" })
    assertTrue("Bilingual/concept cluster must match salary from wage", selected.any { it.id == "m2" })
    assertFalse("Irrelevant garden fact should not appear", selected.any { it.id == "m3" })

    // Verify Gemma 4 E2B Instruct remains primary model and Qwen is absent
    assertEquals("gemma-4-e2b-it", LocalEngineRegistry.DEFAULT_MODEL_ID)
    assertTrue(LocalEngineRegistry.catalog.none { it.id.contains("qwen", ignoreCase = true) })
  }
}
