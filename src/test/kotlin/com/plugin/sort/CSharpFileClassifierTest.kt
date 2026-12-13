package com.plugin.sort

import com.plugin.sort.classifier.CSharpFileClassifier
import com.plugin.sort.model.FileTypeCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class CSharpFileClassifierTest {

    @Test
    fun `detects attribute by base type`() {
        val src = """
            using System;
            namespace Game.Attributes
            {
                public class ReadOnlyAttribute : PropertyAttribute
                {
                }
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.ATTRIBUTE, CSharpFileClassifier.classifySource(src, "ReadOnlyAttribute"))
    }

    @Test
    fun `detects attribute by AttributeUsage decoration`() {
        val src = """
            using System;

            [AttributeUsage(AttributeTargets.Class)]
            public sealed class CustomTag : System.Attribute
            {
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.ATTRIBUTE, CSharpFileClassifier.classifySource(src, "CustomTag"))
    }

    @Test
    fun `detects interface with file-scoped namespace`() {
        val src = """
            namespace Game.Dialogue.Render;

            public interface IDialogueRenderer
            {
                void Render();
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.INTERFACE, CSharpFileClassifier.classifySource(src, "IDialogueRenderer"))
    }

    @Test
    fun `detects abstract class`() {
        val src = """
            namespace Game.Core {
                public abstract class BaseController : MonoBehaviour { }
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.ABSTRACT_CLASS, CSharpFileClassifier.classifySource(src, "BaseController"))
    }

    @Test
    fun `detects static class`() {
        val src = """
            public static class MathExtensions
            {
                public static int Double(this int x) => x * 2;
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.STATIC_CLASS, CSharpFileClassifier.classifySource(src, "MathExtensions"))
    }

    @Test
    fun `detects standard class with attributes and comments`() {
        val src = """
            /// <summary>
            /// Not an interface or enum, just a class!
            /// </summary>
            [UsedImplicitly]
            public partial class GlobalStateFlags : IInitializable, IDisposable
            {
                public enum NestedEnum { A, B }
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.CLASS, CSharpFileClassifier.classifySource(src, "GlobalStateFlags"))
    }

    @Test
    fun `detects record and record struct`() {
        val recordSrc = "public sealed record DialogueEvent(string Id);"
        val recordStructSrc = "public readonly record struct Point(int X, int Y);"
        assertEquals(FileTypeCategory.RECORD, CSharpFileClassifier.classifySource(recordSrc, "DialogueEvent"))
        assertEquals(FileTypeCategory.RECORD, CSharpFileClassifier.classifySource(recordStructSrc, "Point"))
    }

    @Test
    fun `detects readonly struct`() {
        val src = """
            namespace Game.Data;
            public readonly struct GlobalFlagChange
            {
                public GlobalFlag Flag { get; }
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.STRUCT, CSharpFileClassifier.classifySource(src, "GlobalFlagChange"))
    }

    @Test
    fun `detects enum`() {
        val src = """
            namespace Game.Data {
                [Flags]
                public enum GlobalFlag
                {
                    IsRude,
                    IsStupid
                }
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.ENUM, CSharpFileClassifier.classifySource(src, "GlobalFlag"))
    }

    @Test
    fun `detects top-level delegate`() {
        val src = """
            namespace Game.Events;
            public delegate void OnDialogueChanged(string id, bool active);
        """.trimIndent()
        assertEquals(FileTypeCategory.DELEGATE, CSharpFileClassifier.classifySource(src, "OnDialogueChanged"))
    }

    @Test
    fun `prefers declaration matching filename when multiple types exist`() {
        val src = """
            namespace Game.Data {
                public enum HelperMode { Fast, Slow }
                public class DialogueRunner { }
            }
        """.trimIndent()
        assertEquals(FileTypeCategory.CLASS, CSharpFileClassifier.classifySource(src, "DialogueRunner"))
        assertEquals(FileTypeCategory.ENUM, CSharpFileClassifier.classifySource(src, "HelperMode"))
    }

    @Test
    fun `ignores keywords inside comments strings and preprocessor directives`() {
        val src = """
            #region interface FakeRegion
            /* enum FakeComment { A } */
            // struct FakeLineComment
            public class RealClass
            {
                private const string S = "public interface FakeInString {}";
                private const string Raw = ""${'"'}
                    public enum FakeInRawString {}
                ""${'"'};
            }
            #endregion
        """.trimIndent()
        assertEquals(FileTypeCategory.CLASS, CSharpFileClassifier.classifySource(src, "RealClass"))
    }

    @Test
    fun `returns OTHER_CS for empty or top-level statements file`() {
        assertEquals(FileTypeCategory.OTHER_CS, CSharpFileClassifier.classifySource("", "Empty"))
        assertEquals(
            FileTypeCategory.OTHER_CS,
            CSharpFileClassifier.classifySource("using System;\nConsole.WriteLine(\"Hello\");", "Program"),
        )
    }
}
