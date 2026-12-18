package com.servoy.eclipse.debug.script;

import org.mozilla.javascript.annotations.JSFunction;

import com.servoy.base.scripting.annotations.ServoyClientSupport;
import com.servoy.j2db.dataprocessing.FoundSet;
import com.servoy.j2db.dataprocessing.JSDataSet;
import com.servoy.j2db.dataprocessing.Record;
import com.servoy.j2db.documentation.ServoyDocumented;
import com.servoy.j2db.scripting.IConstantsObject;
import com.servoy.j2db.scripting.IJavaScriptType;
import com.servoy.j2db.scripting.IPrefixedConstantsObject;
import com.servoy.j2db.scripting.IReturnedTypesProvider;
import com.servoy.j2db.scripting.IScriptable;
import com.servoy.j2db.scripting.annotations.JSReadonlyProperty;
import com.servoy.j2db.scripting.annotations.JSSignature;

/**
 * Small scriptable classes whose members {@link TypeCreator} turns into JavaScript types in the tests. Each documentation
 * scenario has its own class, because {@link TypeCreator} caches the documentation per class in a static cache.
 */
@SuppressWarnings("unused")
final class TypeCreatorScriptables
{
	private TypeCreatorScriptables()
	{
	}

	public static class Calc implements IScriptable
	{
		public String js_getName()
		{
			return null;
		}

		public void js_setName(String name)
		{
		}

		public Number js_add(Number a, Number b)
		{
			return null;
		}

		public Number js_sum(Number... values)
		{
			return null;
		}

		public Number js_total(Number[] values)
		{
			return null;
		}

		public void js_reset()
		{
		}

		@JSFunction
		public String greet(String who)
		{
			return who;
		}

		@ServoyClientSupport(ng = false, wc = false, sc = false, mc = true)
		public void js_mobileOnly()
		{
		}

		public JSDataSet js_getDataSet()
		{
			return null;
		}

		public String[] js_getNames()
		{
			return null;
		}

		public Object[] js_getValues()
		{
			return null;
		}

		public Object js_getAnything()
		{
			return null;
		}

		public Record js_getRecord()
		{
			return null;
		}

		public FoundSet js_getFoundSet()
		{
			return null;
		}

		public FoundSet js_unrelated()
		{
			return null;
		}

		@JSSignature(arguments = { String.class }, returns = Boolean.class)
		public Object js_check(Object value)
		{
			return null;
		}

		@JSReadonlyProperty
		public String getTitle()
		{
			return null;
		}
	}

	public static class Colors implements IPrefixedConstantsObject
	{
		public static final String RED = "red";
		public static final String BLUE = "blue";

		@Override
		public String getPrefix()
		{
			return "COLORS";
		}
	}

	public static class Sizes implements IConstantsObject
	{
		public static final int SMALL = 1;
	}

	public static class Item implements IJavaScriptType
	{
		public String js_getLabel()
		{
			return null;
		}
	}

	@ServoyDocumented(scriptingName = "Gadget")
	public static class Widget implements IJavaScriptType
	{
		public String js_getLabel()
		{
			return null;
		}
	}

	public static class Shape implements IPrefixedConstantsObject
	{
		public String js_getKind()
		{
			return null;
		}
	}

	public static class Plugin implements IScriptable, IReturnedTypesProvider
	{
		@Override
		public Class< ? >[] getAllReturnedTypes()
		{
			return new Class< ? >[] { Colors.class, Sizes.class, Item.class, Widget.class, Shape.class, Calc.class };
		}

		public String js_getVersion()
		{
			return null;
		}
	}

	@ServoyClientSupport(ng = false, wc = false, sc = false, mc = true)
	public static class MobileOnly implements IScriptable
	{
		public String js_getLabel()
		{
			return null;
		}
	}

	public static class Base implements IScriptable
	{
		public String js_getId()
		{
			return null;
		}
	}

	public static class Derived extends Base
	{
		public String js_getExtra()
		{
			return null;
		}
	}

	@ServoyDocumented(extendsComponent = "Calc")
	public static class Extending implements IScriptable
	{
		public String js_getMore()
		{
			return null;
		}
	}

	@ServoyDocumented(extendsComponent = "NoSuchComponent")
	public static class ExtendingUnknown implements IScriptable
	{
		public String js_getMore()
		{
			return null;
		}
	}

	@Deprecated
	public static class Old implements IScriptable
	{
		public String js_getLabel()
		{
			return null;
		}
	}
}
