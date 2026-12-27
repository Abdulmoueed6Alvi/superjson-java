import io.github.abdulmoueed6alvi.superjson.JsSet;
import io.github.abdulmoueed6alvi.superjson.SuperJson;
import java.math.BigInteger;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Talks to a tRPC (or Next.js) API that uses superjson, the way its
 * TypeScript client would: the input goes out as superjson, and the
 * response's result.data is read back. This runs on a saved response,
 * without a network call:
 *
 *     mvn -q compile && java -cp target/classes examples/TrpcClient.java
 */
public class TrpcClient {
    public static void main(String[] args) {
        // What a client sends as the body (or the ?input=) of a tRPC call.
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("since", Instant.parse("2026-12-01T00:00:00Z"));
        input.put("tags", JsSet.of("java", "trpc"));
        System.out.println(SuperJson.stringify(input));

        // A saved tRPC response: result.data is a superjson payload.
        String response = "{\"result\":{\"data\":{\"json\":{\"id\":\"9007199254740993\",\"createdAt\":"
            + "\"2026-12-20T06:30:15.123Z\",\"tags\":[\"new\"]},\"meta\":{\"values\":{\"id\":[\"bigint\"],"
            + "\"createdAt\":[\"Date\"],\"tags\":[\"set\"]},\"v\":1}}}}";
        Map<?, ?> body = (Map<?, ?>) SuperJson.parseJson(response);
        Map<?, ?> data = (Map<?, ?>) ((Map<?, ?>) body.get("result")).get("data");
        Map<?, ?> post = (Map<?, ?>) SuperJson.deserialize(data);
        BigInteger id = (BigInteger) post.get("id");
        Instant createdAt = (Instant) post.get("createdAt");
        System.out.println(id + " " + createdAt + " " + ((JsSet) post.get("tags")).toList());
    }
}
