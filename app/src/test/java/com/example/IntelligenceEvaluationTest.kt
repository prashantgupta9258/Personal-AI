package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.ConversationContextManager
import com.example.data.chat.ChatPromptBuilder
import com.example.data.documents.DocumentChunker
import com.example.data.documents.DocumentRetriever
import com.example.data.documents.DocumentValidation
import com.example.data.documents.LocalVectorIndex
import com.example.data.documents.ParsedSection
import com.example.data.documents.PdfDocumentParser
import com.example.data.documents.PptxDocumentParser
import com.example.data.documents.XlsxDocumentParser
import com.example.data.reasoning.AnswerConfidence
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.CodeSyntaxValidator
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.vision.OfflineOcrEngine
import com.example.data.vision.VisualLayoutKind
import com.example.domain.model.ChatMessage
import com.example.domain.model.DocumentFormat
import com.example.domain.model.DocumentRecord
import com.example.domain.model.MessageRole
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Automated evaluation & regression benchmark covering all upgraded offline intelligence modules:
 * - Hybrid RAG (BM25 + char n-gram cosine + bilingual concept expansion + RRF + low-relevance gate)
 * - XLSX & PPTX parsing + PDF structuring (headings, tables, multi-column detection, math symbols)
 * - Image OCR layout classification (table / equation / diagram / low-text)
 * - Static code syntax validation across C, C++, Python, Java
 * - Rolling conversation memory fact retention
 * - Common-sense, multi-condition, Hindi/English/Hinglish, ambiguity & unknown-answer detection
 */
@RunWith(RobolectricTestRunner::class)
class IntelligenceEvaluationTest {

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
  fun eval01_xlsxParser_extractsSheetsSharedStringsTablesAndColumnStats() = runTest {
    val file = File.createTempFile("eval_budget_", ".xlsx", context.cacheDir)
    try {
      writeZip(
        file,
        mapOf(
          "xl/sharedStrings.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst><si><t>Item</t></si><si><t>Cost</t></si><si><t>Books</t></si><si><t>Lab Kit</t></si><si><t>Hosting</t></si></sst>
          """.trimIndent(),
          "xl/workbook.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <workbook><sheets><sheet name="Budget" sheetId="1" r:id="rId1"/></sheets></workbook>
          """.trimIndent(),
          "xl/_rels/workbook.xml.rels" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>
          """.trimIndent(),
          "xl/worksheets/sheet1.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
              <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>500</v></c></row>
              <row r="3"><c r="A3" t="s"><v>3</v></c><c r="B3"><v>1500</v></c></row>
              <row r="4"><c r="A4" t="s"><v>4</v></c><c r="B4"><v>1000</v></c></row>
            </sheetData></worksheet>
          """.trimIndent(),
        ),
      )

      assertEquals(DocumentFormat.XLSX, DocumentValidation.detectFormat(null, file.name))
      assertTrue(DocumentValidation.validateHeader(file, DocumentFormat.XLSX).isSuccess)

      val parsed = XlsxDocumentParser().parse(context, file, "budget.xlsx").getOrThrow()
      assertEquals(DocumentFormat.XLSX, parsed.format)
      assertEquals(3, parsed.metadata.rowCount)
      assertEquals(listOf("Item", "Cost"), parsed.metadata.csvHeaders)
      val allText = parsed.sections.joinToString("\n") { it.content }
      assertTrue(allText.contains("Budget"))
      assertTrue(allText.contains("sum=3000.00"))
      assertTrue(allText.contains("avg=1000.00"))
      assertTrue(allText.contains("Item=Lab Kit, Cost=1500"))
    } finally {
      file.delete()
    }
  }

  @Test
  fun eval02_pptxParser_extractsSlidesTitlesBulletsTablesAndNotes() = runTest {
    val file = File.createTempFile("eval_deck_", ".pptx", context.cacheDir)
    try {
      writeZip(
        file,
        mapOf(
          "ppt/slides/slide1.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:sld>
              <p:cSld><p:spTree>
                <p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                  <p:txBody><a:p><a:r><a:t>AI Architecture Overview</a:t></a:r></a:p></p:txBody>
                </p:sp>
                <p:sp><p:txBody>
                  <a:p><a:r><a:t>Runs fully offline on mobile CPU</a:t></a:r></a:p>
                  <a:p><a:r><a:t>Uses hybrid local retrieval</a:t></a:r></a:p>
                </p:txBody></p:sp>
              </p:spTree></p:cSld>
            </p:sld>
          """.trimIndent(),
          "ppt/notesSlides/notesSlide1.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:notes><p:cSld><p:spTree><p:sp><p:txBody>
              <a:p><a:r><a:t>Emphasize zero cloud dependency during demo.</a:t></a:r></a:p>
            </p:txBody></p:sp></p:spTree></p:cSld></p:notes>
          """.trimIndent(),
          "ppt/slides/slide2.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:sld><p:cSld><p:spTree>
              <p:graphicFrame><a:tbl>
                <a:tr><a:tc><a:txBody><a:p><a:r><a:t>Model</a:t></a:r></a:p></a:txBody></a:tc><a:tc><a:txBody><a:p><a:r><a:t>Size</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
                <a:tr><a:tc><a:txBody><a:p><a:r><a:t>Qwen2.5 1.5B</a:t></a:r></a:p></a:txBody></a:tc><a:tc><a:txBody><a:p><a:r><a:t>1.5 GB</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
              </a:tbl></p:graphicFrame>
            </p:spTree></p:cSld></p:sld>
          """.trimIndent(),
        ),
      )

      assertEquals(DocumentFormat.PPTX, DocumentValidation.detectFormat(null, file.name))
      assertTrue(DocumentValidation.validateHeader(file, DocumentFormat.PPTX).isSuccess)

      val parsed = PptxDocumentParser().parse(context, file, "deck.pptx").getOrThrow()
      assertEquals(DocumentFormat.PPTX, parsed.format)
      assertEquals(2, parsed.metadata.pageCount)
      assertTrue(parsed.sections[0].sectionTitle.contains("AI Architecture Overview"))
      assertTrue(parsed.sections[0].content.contains("Speaker Notes:"))
      assertTrue(parsed.sections[0].content.contains("zero cloud dependency"))
      assertTrue(parsed.sections[1].content.contains("| Qwen2.5 1.5B | 1.5 GB |"))
    } finally {
      file.delete()
    }
  }

  @Test
  fun eval03_pdfStructuring_detectsHeadingsTablesAndTwoColumnInterleaving() {
    val raw = """
      CHAPTER 1: INTRODUCTION
      Force = 5 × 10 − 2
      Name     Dept     Score
      Asha     ECE      92
      Rohan    CSE      88
    """.trimIndent()
    val structured = PdfDocumentParser.structureExtractedPage(raw)
    assertTrue(structured.contains("## CHAPTER 1: INTRODUCTION"))
    assertTrue(structured.contains("5 * 10 - 2"))
    assertTrue(structured.contains("| Name | Dept | Score |"))
    assertTrue(structured.contains("| Asha | ECE | 92 |"))
    assertEquals("CHAPTER 1: INTRODUCTION", PdfDocumentParser.detectPrimaryHeading(structured))

    val twoCol = (1..10).joinToString("\n") {
      "This is left column sentence end.       Right column starts right here clearly."
    }
    assertTrue(PdfDocumentParser.looksInterleavedTwoColumn(twoCol))
  }

  @Test
  fun eval04_hybridRag_handlesSynonymsTyposHinglishRelevanceGateAndLatency() {
    val doc = DocumentRecord(
      id = "doc-eval",
      attachmentId = "att-1",
      fileName = "handbook.pdf",
      uriString = "file:///handbook.pdf",
      mimeType = "application/pdf",
      format = DocumentFormat.PDF,
      pageCount = 4,
    )
    val sections = listOf(
      ParsedSection(1, "Page 1: Employee Benefits", "Annual salary and compensation packages are paid on the 1st of every month. Medical insurance is included."),
      ParsedSection(2, "Page 2: Algorithms", "Binary search algorithm operates in O(log n) time on sorted arrays with minimal memory overhead."),
      ParsedSection(3, "Page 3: Tuition Policy", "Total semester tuition cost is 45000 INR payable before the registration deadline."),
      ParsedSection(4, "Page 4: Security", "All passwords must be encrypted using strong hashing algorithms and stored securely."),
    ) + (5..60).map { p ->
      ParsedSection(p, "Page $p: Filler", "General background paragraph $p discussing campus logistics, auditorium booking, and cafeteria timings.")
    }
    val chunks = DocumentChunker.chunkSections(doc.id, sections)

    val startMs = System.currentTimeMillis()
    // Synonym/concept match: "wage" should retrieve Page 1 ("salary and compensation")
    val wageHit = DocumentRetriever.retrieve("What is the employee wage?", listOf(doc), mapOf(doc.id to chunks), 1200)
    assertTrue(wageHit.selectedChunks.any { it.chunk.pageNumber == 1 })
    assertFalse(wageHit.hasLowRelevanceMatch)

    // Typo tolerance: "algorthm" should retrieve Page 2 via char n-gram cosine similarity
    val typoHit = DocumentRetriever.retrieve("Explain binary algorthm complexity", listOf(doc), mapOf(doc.id to chunks), 1200)
    assertTrue(typoHit.selectedChunks.any { it.chunk.pageNumber == 2 })

    // Hinglish semantic retrieval: "fees kitna hai" -> Page 3 ("tuition cost")
    val hinglishHit = DocumentRetriever.retrieve("semester fees kitna hai", listOf(doc), mapOf(doc.id to chunks), 1200)
    assertTrue(hinglishHit.selectedChunks.any { it.chunk.pageNumber == 3 })

    // Irrelevant query honesty gate: should flag low relevance
    val irrelevant = DocumentRetriever.retrieve("volcano eruption lava in Iceland", listOf(doc), mapOf(doc.id to chunks), 1200)
    assertTrue(irrelevant.hasLowRelevanceMatch)
    assertTrue(irrelevant.contextBlock.contains("No passage strongly matched"))

    val elapsedMs = System.currentTimeMillis() - startMs
    assertTrue("Hybrid retrieval over 60 chunks should stay fast (<2000ms), took ${elapsedMs}ms", elapsedMs < 2000L)
    assertTrue(LocalVectorIndex.extractConcepts("kharch budget").contains("c_cost"))
  }

  @Test
  fun eval05_documentChunker_keepsMarkdownTableHeadersAcrossSplits() {
    val rows = (1..30).joinToString("\n") { i -> "| Item $i | Category A | ${i * 100} |" }
    val table = "| Name | Category | Price |\n| --- | --- | --- |\n$rows"
    val chunks = DocumentChunker.chunkSections(
      documentId = "doc-t",
      sections = listOf(ParsedSection(2, "Pricing Table", table)),
      targetChars = 420,
      overlapChars = 60,
    )
    assertTrue(chunks.size >= 2)
    chunks.forEach { ch ->
      assertTrue("Each split table chunk must repeat header row", ch.content.contains("| Name | Category | Price |"))
    }
  }

  @Test
  fun eval06_ocrLayoutClassifier_identifiesDiagramsTablesEquationsAndLowText() {
    assertEquals(
      VisualLayoutKind.LOW_OR_NO_TEXT,
      OfflineOcrEngine.classifyVisualLayout("", 0, 0, false),
    )
    assertEquals(
      VisualLayoutKind.TABLE_DETECTED,
      OfflineOcrEngine.classifyVisualLayout("| A | B | C |\n| --- | --- | --- |\n| 1 | 2 | 3 |", 2, 3, true),
    )
    assertEquals(
      VisualLayoutKind.MATH_EQUATION,
      OfflineOcrEngine.classifyVisualLayout("V = I * R\nR = 10 ohm\nI = 2 amp", 2, 3, false),
    )
    assertEquals(
      VisualLayoutKind.POSSIBLE_DIAGRAM_OR_CHART,
      OfflineOcrEngine.classifyVisualLayout("Input\nCPU\nALU\nRAM\nOutput", 5, 5, false),
    )
  }

  @Test
  fun eval07_codeSyntaxValidator_catchesRealErrorsAcrossLanguages() {
    assertTrue(
      CodeSyntaxValidator.validate(
        "#include <stdio.h>\nint main() { printf(\"hi\"); return 0; }",
        "c",
      ).isClean
    )
    val missingHeader = CodeSyntaxValidator.validate("int main() { printf(\"hi\"); return 0; }", "c")
    assertFalse(missingHeader.isClean)
    assertTrue(missingHeader.issues.any { it.contains("stdio.h") })

    val pyMissingColon = CodeSyntaxValidator.validate("def add(a, b)\n    return a + b", "python")
    assertFalse(pyMissingColon.isClean)
    assertTrue(pyMissingColon.issues.any { it.contains("colon") })

    val unclosedBrace = CodeSyntaxValidator.validate("public class Demo { public static void main(String[] args) {", "java")
    assertFalse(unclosedBrace.isClean)
    assertTrue(unclosedBrace.issues.any { it.contains("unclosed", ignoreCase = true) })

    val stubCode = CodeSyntaxValidator.validate("function solve() {\n  // ...\n}", "javascript")
    assertFalse(stubCode.isClean)
    assertTrue(stubCode.issues.any { it.contains("placeholder") })
  }

  @Test
  fun eval08_conversationMemory_preservesRollingFactsFromDroppedTurns() {
    val longHistory = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "My name is Arjun and always answer in C language.", timestamp = 1),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Sure Arjun! I will answer in C. " + "details ".repeat(140), timestamp = 2),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Explain arrays briefly", timestamp = 3),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Arrays store contiguous elements. " + "more ".repeat(140), timestamp = 4),
    )
    val ctx = ConversationContextManager.buildPrompt(
      history = longHistory,
      latestUserPrompt = "Show a loop example",
      contextWindowTokens = 480,
      reservedOutputTokens = 200,
    )
    assertTrue(ctx.omittedMessageCount > 0)
    assertTrue(ctx.rollingFactsSummary.contains("Arjun"))
    assertTrue(ctx.formattedPrompt.contains("Earlier key facts from this chat"))
  }

  @Test
  fun eval09_endToEndQuestionAccuracyAndConfidenceSuite() {
    // 1. Common sense
    val umbrella = ChatPromptBuilder.buildVerifiedInstantReply("If it is raining outside, should I take an umbrella?")
    assertNotNull(umbrella)
    assertTrue(umbrella!!.contains("umbrella", ignoreCase = true))

    // 2. Ambiguous question asks for clarification
    val ambig = QuestionUnderstandingEngine.analyze("Calculate the force")
    assertTrue(ambig.needsClarification)

    // 3. Unknown answer detection on impossible/live offline fact
    val liveCheck = ChatPromptBuilder.buildVerifiedInstantReply("What is the exact live stock price of Apple right now?")
    assertNotNull(liveCheck)

    // 4. Math verification
    val mathReply = ChatPromptBuilder.buildVerifiedInstantReply("Solve 2x + 6 = 14")
    assertNotNull(mathReply)
    assertTrue(mathReply!!.contains("4"))

    // 5. Degenerate output yields LOW_CONFIDENCE honest unknown response
    val qAnalysis = QuestionUnderstandingEngine.analyze("Explain quantum chromodynamics lattice gauge theory")
    val badLoop = AnswerVerificationEngine.verifyAndRefine(
      analysis = qAnalysis,
      generatedText = "Repeat line alpha beta gamma. ".repeat(10),
    )
    assertEquals(AnswerConfidence.LOW_CONFIDENCE, badLoop.confidence)
    assertTrue(badLoop.refinedAnswer.startsWith(AnswerVerificationEngine.HONEST_UNKNOWN_RESPONSE))

    // 6. Hinglish & Hindi queries detected cleanly
    val hiAnalysis = QuestionUnderstandingEngine.analyze("ओम का नियम क्या है?")
    assertEquals(com.example.data.reasoning.ResponseLanguage.HINDI_DEVANAGARI, hiAnalysis.language)
  }
}
