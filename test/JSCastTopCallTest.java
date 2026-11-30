import arc.func.Boolf;
import modtools.jsfunc.type.CAST;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import rhino.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JSRequest 的求值结果要按目标 Java 类型转换（见 {@link CAST#castTopCall}）。
 * <p>
 * 这里的重点是函数→SAM 接口：Rhino 的 {@code InterfaceAdapter} 创建适配器时要用
 * {@code ScriptRuntime.getTopCallScope()}，不在 top call 作用域里会抛
 * {@code IllegalStateException}，所以转换必须包在 {@code doTopCall} 里。
 * <p>
 * Run with: gradlew test --tests JSCastTopCallTest
 */
class JSCastTopCallTest {
	private static Context    cx;
	private static Scriptable scope;

	@BeforeAll
	static void setUp() {
		cx = Context.enter();
		scope = cx.initStandardObjects();
	}

	@AfterAll
	static void tearDown() {
		Context.exit();
	}

	@Test
	@DisplayName("number converts to the requested primitive type")
	void numberToPrimitive() {
		assertEquals(1, CAST.castTopCall(cx, scope, eval("1.9"), int.class));
		assertEquals(2L, CAST.castTopCall(cx, scope, eval("2"), long.class));
	}

	@Test
	@DisplayName("string concatenation result converts to String")
	void stringConcat() {
		assertEquals("ab", CAST.castTopCall(cx, scope, eval("\"a\" + \"b\""), String.class));
	}

	@Test
	@DisplayName("NativeArray is kept for array targets")
	void nativeArray() {
		Object conv = CAST.castTopCall(cx, scope, eval("[1, 2, 3]"), NativeArray.class);
		assertTrue(conv instanceof NativeArray, "converted = " + conv);
	}

	@Test
	@DisplayName("Object target keeps the script value")
	void objectTarget() {
		Object conv = CAST.castTopCall(cx, scope, eval("[1, 2]"), Object.class);
		assertTrue(conv instanceof NativeArray, "converted = " + conv);
	}

	/** 函数 → SAM 接口：JSRequest 里 WFunction 的 Boolf、ShowUIList 的 Interp 都靠这条路径 */
	@Test
	@DisplayName("a JS function adapts to a SAM interface inside the top call")
	void functionToInterface() {
		Object adapted = CAST.castTopCall(cx, scope, eval("x => x > 0"), Boolf.class);
		assertTrue(adapted instanceof Boolf, "adapted = " + adapted);
		@SuppressWarnings("unchecked") Boolf<Integer> boolf = (Boolf<Integer>) adapted;
		assertTrue(boolf.get(1));
		assertFalse(boolf.get(-1));
	}

	/** 值本身已经是目标类型的实例时直接透传（不创建适配器） */
	@Test
	@DisplayName("a Java value of the target type passes through unchanged")
	void javaValuePassThrough() {
		Boolf<Object> boolf = o -> true;
		assertSame(boolf, CAST.castTopCall(cx, scope, boolf, Boolf.class));
	}

	/** 转不过去就报错，不能悄悄返回一个错类型的对象 */
	@Test
	@DisplayName("an un-convertible value throws instead of leaking through")
	void unConvertibleValueThrows() {
		assertThrows(RuntimeException.class,
		 () -> CAST.castTopCall(cx, scope, Undefined.instance, Boolf.class));
	}

	private static Object eval(String source) {
		return cx.evaluateString(scope, source, "<cast-test>", 1);
	}
}
