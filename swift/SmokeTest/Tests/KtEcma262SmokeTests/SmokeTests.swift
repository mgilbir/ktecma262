import KtEcma262
import XCTest

/// The parts of the library a Swift consumer needs, called from Swift.
///
/// Every error path matters as much as the success path. A Kotlin exception
/// that reaches Swift through a function without `@Throws` does not become a
/// Swift error: it terminates the process. So each throwing function here is
/// made to throw, and a missing annotation shows up as a crash or, through
/// `-warnings-as-errors`, as a `try` the compiler says cannot throw.
final class SmokeTests: XCTestCase {

  /// The Kotlin exception behind a Swift error, which carries the details.
  private func kotlinException(_ error: Error) -> Any? {
    (error as NSError).userInfo["KotlinException"]
  }

  func testCompileAndTest() throws {
    let re = try RegExp.companion.compile(source: "^\\p{Lu}\\w*$", flags: "u")
    let upper: Bool = try re.test(input: "Hello")
    let lower: Bool = try re.test(input: "hello")
    XCTAssertTrue(upper)
    XCTAssertFalse(lower)
  }

  func testExecReportsUtf16Offsets() throws {
    let re = try RegExp.companion.compile(source: "b+", flags: "")
    let input = "😀abbbc"
    let match = try XCTUnwrap(try re.exec(input: input))

    // UTF-16 code units, as in JavaScript: the emoji is two of them.
    XCTAssertEqual(match.index, 3)
    XCTAssertEqual(match.value, "bbb")
    XCTAssertEqual(match.value.utf16.count, 3)

    // Which is what String.Index(utf16Offset:in:) takes.
    let start = String.Index(utf16Offset: Int(match.index), in: input)
    let end = String.Index(utf16Offset: Int(match.index) + match.value.utf16.count, in: input)
    XCTAssertEqual(String(input[start..<end]), "bbb")

    XCTAssertNil(try re.exec(input: "ac"))
  }

  func testCompileOrNull() {
    XCTAssertNil(RegExp.companion.compileOrNull(source: "a(b", flags: ""))
    XCTAssertNil(RegExp.companion.compileOrNull(source: "a", flags: "gq"))
    XCTAssertNotNil(RegExp.companion.compileOrNull(source: "a", flags: "g"))
  }

  func testSyntaxErrorIsASwiftError() {
    XCTAssertThrowsError(try RegExp.companion.compile(source: "a(b", flags: "")) { error in
      guard let e = kotlinException(error) as? RegExpSyntaxError else {
        return XCTFail("expected a RegExpSyntaxError, got \(error)")
      }
      XCTAssertEqual(e.position, 1)
      XCTAssertEqual(e.message, "unterminated group")
      XCTAssertEqual((error as NSError).localizedDescription, "unterminated group")
    }

    // A bad flag is a syntax error too, positioned at the flag.
    XCTAssertThrowsError(try RegExp.companion.compile(source: "a", flags: "gq")) { error in
      XCTAssertEqual((kotlinException(error) as? RegExpSyntaxError)?.position, 1)
    }
  }

  func testStepLimitIsASwiftError() throws {
    let re = try RegExp.companion.compile(source: "(a+)+b", flags: "")
    re.maxSteps = 10_000
    XCTAssertEqual(re.maxSteps, 10_000)
    let input = String(repeating: "a", count: 40)

    XCTAssertThrowsError(try re.test(input: input)) { error in
      guard let e = kotlinException(error) as? RegExpStepLimitError else {
        return XCTFail("expected a RegExpStepLimitError, got \(error)")
      }
      XCTAssertEqual(e.steps, 10_001)
    }
    XCTAssertThrowsError(try re.exec(input: input))
    XCTAssertThrowsError(try re.matchesEntirely(input: input))
    XCTAssertThrowsError(try re.search(input: input))
  }

  func testMatchesEntirely() throws {
    // Not the same as checking exec's match: that finds "a" here.
    let re = try RegExp.companion.compile(source: "a|ab", flags: "")
    XCTAssertTrue(try re.matchesEntirely(input: "ab"))
    XCTAssertFalse(try re.matchesEntirely(input: "abc"))

    // And not the same as ^…$ under m.
    let lines = try RegExp.companion.compile(source: "^a$", flags: "m")
    XCTAssertFalse(try lines.matchesEntirely(input: "a\nb"))
  }

  func testUriAndNumberErrorsAreSwiftErrors() throws {
    XCTAssertEqual(try UriKt.encodeUriComponent("a b"), "a%20b")
    XCTAssertThrowsError(try UriKt.decodeUriComponent("%E0%A4%A")) { error in
      XCTAssertTrue(kotlinException(error) is UriError, "got \(error)")
    }

    XCTAssertEqual(try NumberFormattingKt.toEcmaFixed(1234.5678, fractionDigits: 2), "1234.57")
    XCTAssertThrowsError(try NumberFormattingKt.toEcmaFixed(1.5, fractionDigits: 101)) { error in
      XCTAssertTrue(kotlinException(error) is KotlinIllegalArgumentException, "got \(error)")
    }
  }
}
