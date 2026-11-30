import arc.files.Fi;
import arc.util.Reflect;
import mindustry.Vars;
import mindustry.core.Version;
import mindustry.mod.ModClassLoader;
import mindustry.mod.Mods;
import mindustry.mod.Scripts;
import modtools.ui.comp.input.highlight.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import rhino.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 一轮 code review 里指出的高亮/补全缺陷的回归用例。
 * <p>
 * 每条用例都对应一个「改之前必红」的具体断言：词法层（注释、字符串、null drawable）
 * 用 {@link JavaSyntax}（它没有 outerTask，顺便覆盖 {@code outerTask == null} 的情况），
 * 语义层（作用域、解构、箭头函数、属性链）用 {@link JSSyntax}。
 * <p>
 * Run with: gradlew test --tests JSHighlightRegressionTest
 */
class JSHighlightRegressionTest {
	private static final char CARET = '‸';

	private static Context    cx;
	private static Scriptable scope;
	private static Scriptable left, right;

	@BeforeAll
	static void setUp() {
		Version.number = 159;
		cx = Context.enter();
		scope = new ImporterTopLevel(cx);
		try {
			Vars.mods = (Mods) ihope_lib.MyReflect.unsafe.allocateInstance(Mods.class);
			Scripts scripts = (Scripts) ihope_lib.MyReflect.unsafe.allocateInstance(Scripts.class);
			Reflect.set(Scripts.class, scripts, "context", cx);
			Reflect.set(Scripts.class, scripts, "scope", scope);
			Reflect.set(Mods.class, Vars.mods, "scripts", scripts);

			// Constants.RHINO 的偏移量表在静态初始化时要用 IntVars，而 IntVars 的静态初始化
			// 要求 Vars.dataDirectory / Mods.mainLoader 已经就位（见 ColorTest 的环境搭建）。
			Vars.dataDirectory = Fi.get("./build/tmp/mindustry_data");
			Vars.dataDirectory.mkdirs();
			ModClassLoader loader = new ModClassLoader(JSHighlightRegressionTest.class.getClassLoader());
			Reflect.set(Mods.class, Vars.mods, "mainLoader", loader);
			modtools.IntVars.dataDirectory = Vars.dataDirectory.child("mod_tools").child("b0kkihope");
			modtools.IntVars.dataDirectory.mkdirs();
		} catch (Throwable t) {
			throw new IllegalStateException("Mindustry env setup failed", t);
		}

		left = cx.newObject(scope);
		left.put("xxx", left, cx.newObject(scope));
		left.put("yy", left, cx.newObject(scope));
		scope.put("left", scope, left);

		right = cx.newObject(scope);
		right.put("xxx", right, cx.newObject(scope));
		right.put("yy", right, cx.newObject(scope));
		scope.put("right", scope, right);

		scope.put("$", scope, Context.javaToJS(new Api(), scope));
	}

	public static class Thing {
		public int  health = 1;
		public void heal() {}
	}

	public static class Api {
		public void dialog(arc.func.Cons<Thing> cons) {}
	}

	// ---------- 词法层 ----------

	/**
	 * {@code /*}{@code /} 不是闭合注释：开头消耗掉 {@code /} 和 {@code *}，最后一个 {@code /}
	 * 不能同时充当结尾。最短的合法注释是 {@code /**}{@code /}。
	 */
	@Test
	@DisplayName("/*/ does not close a block comment")
	void shortBlockCommentIsNotClosed() {
		String                     text   = "/*/ return 1;";
		List<JSSyntaxTest.MockToken> tokens = jsTokens(text);
		assertEquals(1, tokens.size(), "everything after /*/ must stay inside the comment: " + tokens);
		assertEquals(text, tokens.get(0).text);
		assertTrue(tokens.get(0).color.equals(Syntax.c_comment), "color = " + tokens.get(0).color);
	}

	@Test
	@DisplayName("/**/ still closes a block comment")
	void emptyBlockCommentStillCloses() {
		List<JSSyntaxTest.MockToken> tokens = jsTokens("/**/ return 1;");
		JSSyntaxTest.MockToken       token  = findToken(tokens, "return");
		assertNotNull(token, "comment closed too late: " + tokens);
		assertTrue(token.color.equals(Syntax.c_keyword), "color = " + token.color);
	}

	/**
	 * {@code "abc\\"} 里的两个反斜杠是转义反斜杠，后面的引号是真正的收尾引号。
	 * 靠 {@code lastChar} 判断转义会把收尾引号误当成被转义的引号，整个后续代码被吞进字符串。
	 */
	@Test
	@DisplayName("a string ending with an escaped backslash still closes")
	void stringEndingWithEscapedBackslashCloses() {
		// JS 文本：s = "abc\\";
		List<JSSyntaxTest.MockToken> tokens = jsTokens("s = \"abc\\\\\";");
		JSSyntaxTest.MockToken       semi   = findToken(tokens, ";");
		assertNotNull(semi, "';' was swallowed by the string: " + tokens);
		assertTrue(semi.color.equals(Syntax.c_operateChar), "';' color = " + semi.color);
	}

	/**
	 * 反引号字符串按单行处理：Mindustry 的旧版 Rhino 不支持跨行模板字符串，
	 * 编辑器和真实能编译的语法保持一致（这是有意为之，不是 bug）。
	 */
	@Test
	@DisplayName("backtick strings stay single-line (old Rhino limitation)")
	void backtickStringsStaySingleLine() {
		List<JSSyntaxTest.MockToken> tokens = jsTokens("`abc\nreturn 1;");
		JSSyntaxTest.MockToken       ret    = findToken(tokens, "return");
		assertNotNull(ret, "template string swallowed the next line: " + tokens);
		assertTrue(ret.color.equals(Syntax.c_keyword), "color = " + ret.color);
	}

	/**
	 * 反斜杠个数是奇数时，收尾引号被转义，字符串没有结束。
	 * 修偶数个的情况不能把奇数个改坏（例如 {@code "\\\"} 的引号是转义的）。
	 */
	@Test
	@DisplayName("an odd number of trailing backslashes still escapes the quote")
	void oddTrailingBackslashesEscapeQuote() {
		// JS 文本：s = "\\\";
		List<JSSyntaxTest.MockToken> tokens = jsTokens("s = \"\\\\\\\";");
		assertNull(findToken(tokens, ";"), "closing quote after an odd backslash run was taken as the end: " + tokens);
	}

	/** 被转义的引号 {@code \"} 不能收尾，否则 {@code "a\""} 会被当成两个字符串。 */
	@Test
	@DisplayName("an escaped quote does not close the string")
	void escapedQuoteDoesNotClose() {
		// JS 文本：s = "a\"";
		List<JSSyntaxTest.MockToken> tokens = jsTokens("s = \"a\\\"\";");
		assertNotNull(findToken(tokens, ";"), "string did not close at the last quote: " + tokens);
	}

	/**
	 * 构造器允许 {@code drawable == null}（纯文本解析模式），highlightingDraw 不能直接解引用它；
	 * 基类和 JavaSyntax 没有 outerTask，也要能跑。
	 */
	@Test
	@DisplayName("null drawable / null outerTask still work")
	void nullDrawableDoesNotThrow() {
		assertDoesNotThrow(() -> new Syntax(null).highlightingDraw("class X {}"));
		assertDoesNotThrow(() -> new JSSyntax(null, scope).highlightingDraw("let a = left;"));
		assertDoesNotThrow(() -> {
			JSSyntaxTest.MockDrawable drawable = new JSSyntaxTest.MockDrawable();
			drawable.text = "return 1;";
			new JavaSyntax(drawable).highlightingDraw("return 1;");
		});
	}

	// ---------- 作用域 / 声明 ----------

	/**
	 * 文本最后一个字符是符号时，forToken 也要跑：{@code {} 块末尾的 } 要弹栈，
	 * 否则块里声明的名字会留在补全候选里。
	 */
	@Test
	@DisplayName("the last character of the text is still processed as a token")
	void lastCharacterIsProcessed() {
		Set<String> names = localNamesOf("{ let inner = 1; }");
		assertFalse(names.contains("inner"), "block scope leaked at EOF: " + names);
	}

	/** {@code let {a = 1} = obj} 的 } 是解构模式的收尾，不能弹掉外层的块作用域。 */
	@Test
	@DisplayName("a default value inside object destructuring does not pop the block scope")
	void destructuringDefaultKeepsBlockScope() {
		List<JSSyntaxTest.MockToken> x = findTokens(jsTokens("{ let {a = 1} = left; let x = 2; } x;"), "x");
		assertTrue(x.size() >= 2, "expected declaration + usage, got " + x);
		assertFalse(x.get(x.size() - 1).color.equals(JSSyntax.c_localvar),
		 "block scope was popped early, 'x' leaks out");
	}

	/** 逗号分隔的多个声明项，前一项的右值状态（数组字面量）不能影响下一项的绑定。 */
	@Test
	@DisplayName("declValueNested resets at the next declarator")
	void declarationStateResetsAtComma() {
		assertBase("let v = [left], w = right;\nw.‸", right);
	}

	// ---------- 标识符 / 属性链 ----------

	/**
	 * {@code function(){}; bar} 中间没有 token 经过，bar 不能因为 lastToken == "function" 被当成函数名。
	 */
	@Test
	@DisplayName("an anonymous function does not poison the next identifier")
	void anonymousFunctionDoesNotPoisonNextToken() {
		JSSyntax syntax = syntaxOf("const f = function() {};\nleft.‸");
		assertSame(left, syntax.cursorObj, "base object");

		JSSyntaxTest.MockToken token = findToken(jsTokens("const f = function() {};\nleft;"), "left");
		assertNotNull(token, "token 'left' missing");
		assertFalse(token.color.equals(Syntax.c_functions), "'left' was taken as a function name: " + token.color);
	}

	/** {@code obj.x} 里 x 是属性名，即使本地作用域里也有个 x，也不能被它截胡。 */
	@Test
	@DisplayName("a local variable does not shadow member access")
	void localVariableDoesNotShadowProperty() {
		assertBase("let xxx = left;\nright.xxx.‸", (Scriptable) right.get("xxx", right));
	}

	// ---------- 箭头函数 ----------

	/** 表达式机身（没有花括号）的箭头参数要立刻进作用域，并且能拿到推导出来的类型。 */
	@Test
	@DisplayName("expression-bodied arrow parameter gets its inferred type")
	void expressionArrowParameterIsBound() {
		Set<String> ids = idsOf(baseOf("$.dialog(d => d.‸)"));
		assertTrue(ids.contains("heal"), "expected members of Thing, got " + ids);
	}

	/** 机身在嵌套调用里时，作用域不能因为 '(' / ')' 提前退出。 */
	@Test
	@DisplayName("expression-bodied arrow scope survives nested calls")
	void expressionArrowParameterInsideNestedCall() {
		Set<String> ids = idsOf(baseOf("$.dialog(d => fn(d.‸))"));
		assertTrue(ids.contains("heal"), "expected members of Thing, got " + ids);
	}

	/** 表达式机身结束后作用域要退出，不能把参数泄漏到后面的语句。 */
	@Test
	@DisplayName("expression-bodied arrow parameter does not leak past the expression")
	void expressionArrowParameterDoesNotLeak() {
		JSSyntax syntax = syntaxOf("$.dialog(d => d.heal());\nd.‸");
		assertSame(syntax.customScope, syntax.cursorObj, "arrow parameter leaked out of the expression");
	}

	// ---------- helpers ----------

	/** 光标停在 '.' 之前跑一遍高亮，取补全会用的基对象 */
	private static JSSyntax syntaxOf(String marked) {
		int cursor = marked.indexOf(CARET);
		assertTrue(cursor >= 0, "case without a caret");
		String text = marked.replace(String.valueOf(CARET), "");

		JSSyntaxTest.MockDrawable drawable = new JSSyntaxTest.MockDrawable();
		drawable.text = text;
		drawable.cursor = dotBefore(text, cursor);

		JSSyntax syntax = new JSSyntax(drawable, scope);
		syntax.js_prop = true;
		syntax.highlightingDraw(text);
		return syntax;
	}

	private static List<JSSyntaxTest.MockToken> jsTokens(String text) {
		JSSyntaxTest.MockDrawable drawable = new JSSyntaxTest.MockDrawable();
		drawable.text = text;
		drawable.cursor = text.length();
		new JSSyntax(drawable, scope).highlightingDraw(text);
		return drawable.tokens;
	}

	private static Set<String> localNamesOf(String text) {
		Set<String> names = new HashSet<>();
		JSSyntaxTest.MockDrawable drawable = new JSSyntaxTest.MockDrawable();
		drawable.text = text;
		drawable.cursor = text.length();
		JSSyntax syntax = new JSSyntax(drawable, scope);
		syntax.highlightingDraw(text);
		syntax.eachLocalName(names::add);
		return names;
	}

	private static void assertBase(String marked, Scriptable expected) {
		assertEquals(expected, baseOf(marked), "base object");
	}

	private static Scriptable baseOf(String marked) {
		return syntaxOf(marked).cursorObj;
	}

	private static Set<String> idsOf(Scriptable base) {
		if (base == null) return Set.of();
		Object[] ids = base instanceof ScriptableObject ? ScriptableObject.getPropertyIds(base) : base.getIds();
		Set<String> names = new HashSet<>();
		for (Object id : ids) names.add(String.valueOf(id));
		return names;
	}

	/** 光标前那个词左边是否是 '.'，是就返回点的下标——和 Tester 补全时的光标位置一致 */
	private static int dotBefore(String text, int cursor) {
		int i = cursor;
		while (i > 0 && Character.isJavaIdentifierPart(text.charAt(i - 1))) i--;
		return i > 0 && text.charAt(i - 1) == '.' ? i - 1 : cursor;
	}

	private static JSSyntaxTest.MockToken findToken(List<JSSyntaxTest.MockToken> tokens, String text) {
		for (JSSyntaxTest.MockToken t : tokens) if (t.text.equals(text)) return t;
		return null;
	}

	private static List<JSSyntaxTest.MockToken> findTokens(List<JSSyntaxTest.MockToken> tokens, String text) {
		List<JSSyntaxTest.MockToken> out = new ArrayList<>();
		for (JSSyntaxTest.MockToken t : tokens) if (t.text.equals(text)) out.add(t);
		return out;
	}
}
