package jrace.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import jrace.agent.AgentOptions;
import jrace.agent.ClassFilter;
import jrace.report.Json;

class OptionsAndReportTest {

    @Test
    void parsesAgentOptions() {
        AgentOptions o = AgentOptions.parse("detector=dual,include=com.example.*;org.foo.Bar,exclude=com.example.gen.*,"
                + "out=r.json,text=none,stacks=full,depth=8,dualFail=warn");
        assertEquals("dual", o.detector);
        assertEquals(List.of("com.example.*", "org.foo.Bar"), o.include);
        assertEquals(List.of("com.example.gen.*"), o.exclude);
        assertEquals("r.json", o.out);
        assertEquals("none", o.text);
        assertTrue(o.fullStacks);
        assertEquals(8, o.depth);
        assertFalse(o.dualFailExit);
        assertEquals("fasttrack", AgentOptions.parse(null).detector);
        assertThrows(IllegalArgumentException.class, () -> AgentOptions.parse("colour=blue"));
    }

    @Test
    void classFilterNeverInstrumentsJdkOrJRace() {
        ClassFilter all = new ClassFilter(List.of(), List.of());
        assertTrue(all.accept("com/example/App"));
        assertFalse(all.accept("java/lang/String"));
        assertFalse(all.accept("jdk/internal/misc/Unsafe"));
        assertFalse(all.accept("sun/misc/Unsafe"));
        assertFalse(all.accept("jrace/runtime/Hooks"));
    }

    @Test
    void classFilterPatterns() {
        ClassFilter f = new ClassFilter(List.of("com.example.*", "org.foo.Bar"), List.of("com.example.gen.*"));
        assertTrue(f.accept("com/example/App"));
        assertTrue(f.accept("com/example/sub/Deep"));
        assertFalse(f.accept("com/example/gen/Generated"));
        assertTrue(f.accept("org/foo/Bar"));
        assertTrue(f.accept("org/foo/Bar$Inner"));
        assertFalse(f.accept("org/foo/Barn"));
        assertFalse(f.accept("org/other/X"));
    }

    @Test
    void jsonRoundTrip() {
        String text = Json.write(Map.of("name", "a\"b\\c\n", "n", 42L, "list", List.of(1.5, true, "x")));
        @SuppressWarnings("unchecked")
        Map<String, Object> back = (Map<String, Object>) Json.parse(text);
        assertEquals("a\"b\\c\n", back.get("name"));
        assertEquals(42L, back.get("n"));
        assertEquals(List.of(1.5, true, "x"), back.get("list"));
        assertEquals(null, Json.parse("null"));
    }
}
