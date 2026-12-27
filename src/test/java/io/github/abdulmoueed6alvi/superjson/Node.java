package io.github.abdulmoueed6alvi.superjson;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Runs src/test/js/compat.mjs with Node (skipped without node and
 * {@code npm ci} there, unless SUPERJSON_REQUIRE_JS=1).
 */
final class Node {
    static final Path JS_DIR = Paths.get("src", "test", "js");

    private Node() {
    }

    static String node() {
        String path = System.getenv("PATH");
        boolean haveModules = Files.isDirectory(JS_DIR.resolve("node_modules").resolve("superjson"));
        if (path != null && haveModules) {
            for (String dir : path.split(File.pathSeparator)) {
                for (String name : new String[] {"node", "node.exe"}) {
                    File f = new File(dir, name);
                    if (f.isFile() && f.canExecute()) {
                        return f.getAbsolutePath();
                    }
                }
            }
        }
        if ("1".equals(System.getenv("SUPERJSON_REQUIRE_JS"))) {
            fail("node and src/test/js/node_modules are needed: cd src/test/js && npm ci");
        }
        assumeTrue(false, "needs node and `npm ci` in src/test/js");
        return null;
    }

    /** Runs compat.mjs with this JSON on stdin and returns what it prints. */
    static String compat(String input, String... args) throws IOException, InterruptedException {
        java.util.List<String> cmd = new java.util.ArrayList<>(java.util.Arrays.asList(node(), JS_DIR.resolve("compat.mjs").toString()));
        cmd.addAll(java.util.Arrays.asList(args));
        Process p = new ProcessBuilder(cmd)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        Thread writer = new Thread(() -> {
            try (OutputStream out = p.getOutputStream()) {
                out.write(input.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        writer.start();
        String out;
        try (InputStream in = p.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            in.transferTo(b);
            out = b.toString(StandardCharsets.UTF_8);
        }
        writer.join();
        if (p.waitFor() != 0) {
            fail("compat.mjs failed");
        }
        return out;
    }
}
