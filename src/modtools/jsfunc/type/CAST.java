package modtools.jsfunc.type;

import modtools.jsfunc.IScript;
import rhino.*;

public interface CAST {

	// 转换方法
	static Object unwrap(Object o) {
		if (o instanceof Wrapper) {
			return ((Wrapper) o).unwrap();
		}
		if (o instanceof Undefined) {
			return "undefined";
		}
		return o;
	}

	static Class<?> basic(Class<?> type) {
		type = box(type);
		if (Number.class.isAssignableFrom(type)) return Number.class;
		if (type == Boolean.class) return Boolean.class;
		return type;
	}
	static Class<?> box(Class<?> type) {
		if (!type.isPrimitive()) return type;
		if (type == boolean.class) return Boolean.class;
		if (type == byte.class) return Byte.class;
		if (type == char.class) return Character.class;
		if (type == short.class) return Short.class;
		if (type == int.class) return Integer.class;
		if (type == float.class) return Float.class;
		if (type == long.class) return Long.class;
		if (type == double.class) return Double.class;
		return type;
		// return TO_BOX_MAP.get(type, type);
	}
	static Class<?> unbox(Class<?> type) {
		if (type.isPrimitive()) return type;
		if (type == Boolean.class) return boolean.class;
		if (type == Byte.class) return byte.class;
		if (type == Character.class) return char.class;
		if (type == Short.class) return short.class;
		if (type == Integer.class) return int.class;
		if (type == Float.class) return float.class;
		if (type == Long.class) return long.class;
		if (type == Double.class) return double.class;
		// it should not reach
		return type;
	}

	static Object cast(Object o, Class<?> cl) {
		return Context.jsToJava(o, cl);
	}
	/**
	 * 把 JS 求值结果按目标类型转成 Java 值。
	 * <p>
	 * 不能直接调 {@link Context#jsToJava}：函数转 Java 接口（{@code Boolf}/{@code Cons}/{@code Interp}
	 * 这类 SAM）时，Rhino 要用 {@code ScriptRuntime.getTopCallScope()} 去创建适配器，不在 top call
	 * 作用域里会抛 {@code IllegalStateException}。JSRequest 的按钮回调不在脚本调用栈里，所以要自己
	 * 开一层。
	 *
	 * @param cx     Rhino 上下文（会作为 top call 的上下文）
	 * @param scope  脚本作用域，同时作为 top call 的 thisObj 兜底
	 * @param o      JS 求值结果
	 * @param type   目标 Java 类型
	 */
	static Object castTopCall(Context cx, Scriptable scope, Object o, Class<?> type) {
		return ScriptRuntime.doTopCall((_, _, _, _) -> Context.jsToJava(o, type),
		 cx, scope, null, null, false);
	}
	static Object asJS(Object o) {
		return Context.javaToJS(o, IScript.scope);
	}
	static Object toFloat(float f) {
		return f;
	}
	static Object toInt(int i) {
		return i;
	}
	static Object toDouble(double d) {
		return d;
	}
	static Object toLong(long l) {
		return l;
	}
	static Object toByte(byte i) {
		return i;
	}
	static Object toShort(short i) {
		return i;
	}
}
