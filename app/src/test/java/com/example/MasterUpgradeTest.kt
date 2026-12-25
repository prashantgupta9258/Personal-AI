package com.example

import com.example.data.ai.ConversationContextManager
import com.example.data.chat.ChatPromptBuilder
import com.example.data.documents.DocumentProcessor
import com.example.data.documents.DocumentValidation
import com.example.data.documents.LocalVectorIndex
import com.example.data.reasoning.AnswerConfidence
import com.example.data.reasoning.AnswerVerificationEngine
import com.example.data.reasoning.CodeSyntaxValidator
import com.example.data.reasoning.ContextResolver
import com.example.data.reasoning.QuestionUnderstandingEngine
import com.example.data.reasoning.ResponseLanguage
import com.example.data.util.AttachmentUtils
import com.example.domain.model.ChatMessage
import com.example.domain.model.DocumentFormat
import com.example.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Comprehensive verification tests for the Master Upgrade:
 * - Bilingual context & follow-up language inheritance
 * - Fabricated confidence % scrubbing, multi-part completeness & Hinglish contradiction checks
 * - Code syntax & read-only security pattern scanning (incl. Go, Rust, SQL, HTML, PHP)
 * - Vector index maxGrams bound enforcement & new bilingual concept clusters
 * - Rolling memory fact retention across dropped turns
 * - Document MIME types, filename sanitization, SHA-256 duplicate detection
 * - Accurate Gemma 4 E2B / XLSX / PPTX self-info (zero Qwen references)
 */
class MasterUpgradeTest {

  @Test
  fun contextResolver_resolvesAdvantagesAndInheritsHinglishLanguage() {
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Solar energy kya hai?"),
      ChatMessage(
        conversationId = "c1",
        role = MessageRole.ASSISTANT,
        content = "Solar energy suraj ki roshni se milne wali renewable energy hai.",
      ),
    )

    val enFollowUp = ContextResolver.resolve("What about its advantages?", history)
    assertTrue(enFollowUp.isFollowUp)
    assertEquals(ResponseLanguage.HINGLISH, enFollowUp.inheritedLanguage)
    assertTrue(enFollowUp.contextCue.contains("Resolved topic from earlier turn", ignoreCase = true))

    val hiFollowUp = ContextResolver.resolve("iske fayde batao", history)
    assertTrue(hiFollowUp.isFollowUp)
    assertEquals(ResponseLanguage.HINGLISH, hiFollowUp.inheritedLanguage)

    val plan = ChatPromptBuilder.buildPlan(
      prompt = "advantages?",
      history = history,
      userTemperature = 0.4f,
      userMaxOutputTokens = 400,
      hasAttachedDocs = false,
      hasImages = false,
      modelContextWindow = 2048,
    )
    assertTrue("Expected short neutral follow-up to inherit Hinglish reply cue", plan.systemInstruction.contains("Hinglish", ignoreCase = true))
  }

  @Test
  fun verificationEngine_scrubsFabricatedConfidenceAndFlagsMissingSubQuestions() {
    val analysis = QuestionUnderstandingEngine.analyze("Explain photosynthesis")
    val report = AnswerVerificationEngine.verifyAndRefine(
      analysis = analysis,
      generatedText = "Photosynthesis converts sunlight into chemical energy. I am 99% confident this is 100% accurate.",
    )
    assertFalse("Must strip fabricated confidence %", report.refinedAnswer.contains("99% confident", ignoreCase = true))
    assertFalse("Must strip fabricated accuracy %", report.refinedAnswer.contains("100% accurate", ignoreCase = true))
    assertEquals(AnswerConfidence.PARTIAL_CONFIDENCE, report.confidence)
    assertTrue(report.issuesDetected.any { it.contains("confidence", ignoreCase = true) })

    val multiQ = QuestionUnderstandingEngine.analyze(
      "1) What is photosynthesis?\n2) Explain Newton's second law of motion."
    )
    assertTrue("Expected >= 2 sub-questions", multiQ.subQuestions.size >= 2)
    val multiReport = AnswerVerificationEngine.verifyAndRefine(
      analysis = multiQ,
      generatedText = "Photosynthesis is the process plants use to convert sunlight, water, and carbon dioxide into glucose.",
    )
    assertTrue(
      "Expected warning for missing second sub-question",
      multiReport.issuesDetected.any { it.contains("may not have answered part", ignoreCase = true) },
    )
  }

  @Test
  fun verificationEngine_detectsHinglishPolarityContradiction() {
    val analysis = QuestionUnderstandingEngine.analyze("Kya HTML programming language hai?")
    val report = AnswerVerificationEngine.verifyAndRefine(
      analysis = analysis,
      generatedText = "Haan, yeh sahi hai. Lekin yeh sahi nahi hai kyunki HTML markup language hai.",
    )
    assertTrue(report.issuesDetected.any { it.contains("contradiction", ignoreCase = true) })
    assertEquals(AnswerConfidence.PARTIAL_CONFIDENCE, report.confidence)
  }

  @Test
  fun codeValidator_supportsNewLanguagesAndFlagsUnsafePatternsWithoutExecuting() {
    val goCode = """
      package main
      import "fmt"
      func main() {
          fmt.Println("hello")
      }
    """.trimIndent()
    val goRes = CodeSyntaxValidator.validate(goCode)
    assertEquals("go", goRes.language)
    assertTrue(goRes.isClean)
    assertTrue(goRes.securityWarnings.isEmpty())

    val rustCode = """
      fn main() {
          println!("hello");
      }
    """.trimIndent()
    val rustRes = CodeSyntaxValidator.validate(rustCode)
    assertEquals("rust", rustRes.language)
    assertTrue(rustRes.isClean)

    val sqlDanger = "DELETE FROM users;\nDROP TABLE sessions;"
    val sqlRes = CodeSyntaxValidator.validate(sqlDanger)
    assertEquals("sql", sqlRes.language)
    assertTrue(sqlRes.securityWarnings.any { it.contains("DROP TABLE", ignoreCase = true) })
    assertTrue(sqlRes.securityWarnings.any { it.contains("WHERE", ignoreCase = true) })

    val pyDanger = "import os\nos.system('rm -rf /tmp/test')\neval('1+1')"
    val pyRes = CodeSyntaxValidator.validate(pyDanger, "python")
    assertTrue(pyRes.securityWarnings.any { it.contains("os.system", ignoreCase = true) })
    assertTrue(pyRes.securityWarnings.any { it.contains("eval", ignoreCase = true) })

    val htmlBad = "<html><body><script>alert(1)</body></html>"
    val htmlRes = CodeSyntaxValidator.validate(htmlBad)
    assertEquals("html", htmlRes.language)
    assertFalse(htmlRes.isClean)

    // Ensure VerificationEngine surfaces code security notes in final report
    val codeA = QuestionUnderstandingEngine.analyze("Write SQL cleanup query")
    val verified = AnswerVerificationEngine.verifyAndRefine(
      analysis = codeA,
      generatedText = "Here is the query:\n```sql\nDROP TABLE old_logs;\n```",
    )
    assertTrue(verified.issuesDetected.any { it.contains("Security note", ignoreCase = true) })
  }

  @Test
  fun vectorIndex_enforcesMaxGramsCapAndMatchesNewBilingualConcepts() {
    val longText = (1..200).joinToString(" ") { "uniqueToken$it alphaBetaGamma$it" }
    val counts = LocalVectorIndex.extractCharNgramCounts(longText, maxGrams = 50)
    assertTrue("Expected counts.size <= 50, got ${counts.size}", counts.size <= 50)

    val eduConcepts = LocalVectorIndex.extractConcepts("pariksha syllabus semester")
    assertTrue(eduConcepts.contains("c_education"))

    val healthConcepts = LocalVectorIndex.extractConcepts("doctor blood report dawai")
    assertTrue(healthConcepts.contains("c_health"))

    val locConcepts = LocalVectorIndex.extractConcepts("office branch shahar")
    assertTrue(locConcepts.contains("c_location"))
  }

  @Test
  fun contextManager_retainsRollingHindiConstraintsAndFilenames() {
    val history = listOf(
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Yaad rakhna report.xlsx ka budget 50000 rs hai."),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Got it. ".repeat(140)),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Now explain arrays in C with full detail."),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Arrays store contiguous elements. ".repeat(120)),
      ChatMessage(conversationId = "c1", role = MessageRole.USER, content = "Explain pointers in C too."),
      ChatMessage(conversationId = "c1", role = MessageRole.ASSISTANT, content = "Pointers hold memory addresses and support efficient passing by reference. ".repeat(20)),
    )
    val ctx = ConversationContextManager.buildPrompt(
      history = history,
      latestUserPrompt = "Summarize my earlier file budget",
      contextWindowTokens = 700,
      reservedOutputTokens = 350,
    )
    assertTrue("Expected dropped rolling fact to be retained, omitted=${ctx.omittedMessageCount}, summary='${ctx.rollingFactsSummary}'", ctx.rollingFactsSummary.contains("report.xlsx"))
    assertTrue(ctx.formattedPrompt.contains("Earlier key facts from this chat"))
  }

  @Test
  fun documentValidationAndDuplicateSha256DetectionWorkAccurately() {
    assertTrue(DocumentValidation.SUPPORTED_PICKER_MIME_TYPES.contains("text/markdown"))
    assertTrue(DocumentValidation.SUPPORTED_PICKER_MIME_TYPES.contains("text/tab-separated-values"))
    assertEquals(DocumentFormat.TXT, DocumentValidation.detectFormat("text/markdown", "notes.md"))
    assertEquals(DocumentFormat.CSV, DocumentValidation.detectFormat("text/tab-separated-values", "data.tsv"))

    val sanitized = AttachmentUtils.sanitizeDisplayName("../../etc/.secret file?.pdf", "fallback.pdf")
    assertFalse(sanitized.contains(".."))
    assertFalse(sanitized.contains('/'))
    assertFalse(sanitized.startsWith('.'))
    assertTrue(sanitized.endsWith(".pdf"))

    val tempDir = Files.createTempDirectory("personal_ai_dup_test").toFile()
    try {
      val f1 = File(tempDir, "doc1.txt").apply { writeText("Exact same offline document content 12345") }
      val f2 = File(tempDir, "doc2.txt").apply { writeText("Exact same offline document content 12345") }
      val f3 = File(tempDir, "doc3.txt").apply { writeText("Different document content 67890") }

      val h1 = DocumentProcessor.computeSha256(f1)
      val h2 = DocumentProcessor.computeSha256(f2)
      val h3 = DocumentProcessor.computeSha256(f3)
      assertNotNull(h1)
      assertEquals(h1, h2)
      assertFalse(h1 == h3)

      val dupId = DocumentProcessor.findDuplicateByHash(f2, listOf("id_1" to f1, "id_3" to f3))
      assertEquals("id_1", dupId)

      val uniqueId = DocumentProcessor.findDuplicateByHash(f3, listOf("id_1" to f1))
      assertNull(uniqueId)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun selfInfoReflectsGemma4AndAllSupportedFormatsWithoutQwen() {
    val enInfo = ChatPromptBuilder.buildVerifiedInstantReply("what can you do?")
    assertNotNull(enInfo)
    assertTrue(enInfo!!.contains("XLSX"))
    assertTrue(enInfo.contains("PPTX"))
    assertTrue(enInfo.contains("Gemma 4 E2B Vision"))
    assertFalse(enInfo.contains("Qwen", ignoreCase = true))

    val hiInfo = ChatPromptBuilder.buildVerifiedInstantReply("tum kya kar sakti ho?")
    assertNotNull(hiInfo)
    assertTrue(hiInfo!!.contains("XLSX"))
    assertTrue(hiInfo.contains("Gemma 4 E2B Vision"))
    assertFalse(hiInfo.contains("Qwen", ignoreCase = true))
  }

  @Test
  fun verificationEngine_preservesValidCppStudentManagementSystemWithRepeatedBoilerplate() {
    val cppProgram = """
      Here is a complete C++ OOP Student Management System:

      ```cpp
      #include <iostream>
      #include <vector>
      #include <string>
      using namespace std;

      class Student {
      private:
          int rollNo;
          string name;
          double marks;
      public:
          Student(int r, string n, double m) : rollNo(r), name(n), marks(m) {}
          int getRollNo() const { return rollNo; }
          void display() const {
              cout << "------------------------\n";
              cout << "Roll No: " << rollNo << "\n";
              cout << "Name: " << name << "\n";
              cout << "Marks: " << marks << "\n";
          }
      };

      class StudentManager {
      private:
          vector<Student> students;
      public:
          void addStudent() {
              int r; string n; double m;
              cout << "------------------------\n";
              cout << "Enter roll no: "; cin >> r;
              cin.ignore();
              cout << "Enter name: "; getline(cin, n);
              cout << "Enter marks: "; cin >> m;
              students.push_back(Student(r, n, m));
          }
          void updateStudent() {
              int r; string n; double m;
              cout << "------------------------\n";
              cout << "Enter roll no: "; cin >> r;
              cin.ignore();
              cout << "Enter name: "; getline(cin, n);
              cout << "Student not found!\n";
          }
          void deleteStudent() {
              int r;
              cout << "------------------------\n";
              cout << "Enter roll no: "; cin >> r;
              cin.ignore();
              cout << "Student not found!\n";
          }
          void searchStudent() {
              int r;
              cout << "------------------------\n";
              cout << "Enter roll no: "; cin >> r;
              cin.ignore();
              cout << "Student not found!\n";
          }
          void showAll() const {
              for (const auto& s : students) s.display();
          }
      };

      int main() {
          StudentManager sm;
          sm.addStudent();
          sm.updateStudent();
          sm.deleteStudent();
          sm.searchStudent();
          sm.showAll();
          return 0;
      }
      ```

      This program uses encapsulation (`Student` and `StudentManager` classes) to manage records cleanly.
    """.trimIndent()

    val analysis = QuestionUnderstandingEngine.analyze("WAP in c++ for student managment system in oops")
    val report = AnswerVerificationEngine.verifyAndRefine(analysis, cppProgram)
    assertFalse(
      "Valid C++ OOP program must NEVER be discarded as a repetition loop: ${report.refinedAnswer.take(120)}",
      report.refinedAnswer.contains("stuck repeating itself", ignoreCase = true),
    )
    assertTrue(report.refinedAnswer.contains("class Student"))
    assertTrue(report.refinedAnswer.contains("StudentManager"))

    // Also ensure genuine prose loops are still caught
    assertTrue(
      AnswerVerificationEngine.isDegenerateLoop(
        "The answer is simple. The answer is simple. The answer is simple. The answer is simple."
      )
    )

    // Ensure a real trailing loop inside code salvages the valid prefix instead of returning "I don't know"
    val loopingCode = """
      ```cpp
      #include <iostream>
      using namespace std;
      int main() {
          int rollNo = 101;
          string studentName = "Aarav";
          cout << rollNo << " " << studentName << endl;
          studentRecords.push_back(currentStudent);
          studentRecords.push_back(currentStudent);
          studentRecords.push_back(currentStudent);
          studentRecords.push_back(currentStudent);
          studentRecords.push_back(currentStudent);
      }
      ```
    """.trimIndent()
    val salvagedReport = AnswerVerificationEngine.verifyAndRefine(analysis, loopingCode)
    assertFalse(salvagedReport.refinedAnswer.contains("stuck repeating itself", ignoreCase = true))
    assertTrue(salvagedReport.refinedAnswer.contains("#include <iostream>"))
    assertTrue(salvagedReport.refinedAnswer.contains("kept the clean part", ignoreCase = true))

    // Ensure RepetitionLoopGuard does NOT stop mid-stream on repeated C++ divider/IO lines
    val guard = com.example.data.ai.RepetitionLoopGuard()
    val streamedCpp = cppProgram.substringBefore("```", "") + "```cpp\n" + cppProgram.substringAfter("```cpp\n").substringBeforeLast("```")
    assertEquals(com.example.data.ai.LoopCheckResult.Ok, guard.check(streamedCpp))
  }
}
