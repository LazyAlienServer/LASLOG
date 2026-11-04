package org.las.log.probe;

import static org.assertj.core.api.Assertions.*;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Compile against actual generated tables, not hand-written typed fields. */
class GeneratedSchemaCompilationTest {
    @TempDir Path output;
    static Stream<Arguments> cases() {
        return Stream.of(
                Arguments.of("valid UUID projection", "sql.select(PROJECTS.ID).from(PROJECTS)"
                        + ".where(PROJECTS.ID.eq(java.util.UUID.randomUUID())).fetch();", true),
                Arguments.of("removed or misspelled column", "sql.select(PROJECTS.MISSING_COLUMN).from(PROJECTS).fetch();", false),
                Arguments.of("wrong value type", "sql.update(PROJECTS).set(PROJECTS.VERSION, \"wrong\").execute();", false));
    }
    @ParameterizedTest(name="{0}") @MethodSource("cases")
    void ossGeneratedSchemaChecksColumnAndValueTypes(String description,String operation,boolean expected) throws Exception {
        var compiler=ToolProvider.getSystemJavaCompiler();
        assertThat(compiler).as("Compiler must be available from JDK21").isNotNull();
        var diagnostics=new DiagnosticCollector<JavaFileObject>();
        var source=new SimpleJavaFileObject(URI.create("string:///SchemaProbe.java"),JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignored) {
                return "import static org.las.log.probe.generated.Tables.*;"
                        + " class SchemaProbe { void query(org.jooq.DSLContext sql) { "+operation+" } }";
            }
        };
        try(var files=compiler.getStandardFileManager(diagnostics,Locale.ROOT,null)) {
            var result=compiler.getTask(null,files,diagnostics,
                    List.of("-proc:none","--release","21","-classpath",System.getProperty("probe.compileClasspath"),
                            "-d",output.toString()),null,List.of(source)).call();
            assertThat(result).as(description).isEqualTo(expected);
            if(!expected) assertThat(diagnostics.getDiagnostics()).anyMatch(d->d.getKind()==javax.tools.Diagnostic.Kind.ERROR);
        }
    }
}
