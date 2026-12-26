import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

import io.gatling.javaapi.core.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

public class WorkspaceSimulation extends Simulation {
  private static final String API = "/api/v1/questions";
  private static final Path OUTPUT = Path.of(System.getenv("RUN_DIR"));
  private static final int WARMUP = Integer.parseInt(System.getenv("WARMUP"));
  private static final int SECONDS = Integer.parseInt(System.getenv("MEASURE"));
  private static final boolean STRESS = Boolean.parseBoolean(System.getenv("STRESS"));
  private static long START;

  private static synchronized Session sample(Session session, String operation) {
    long now = System.currentTimeMillis();
    long begin = session.getLong("begin");
    if (operation.equals("rejected") && begin < START + WARMUP * 1000L) {
      operation = "warmup-rejected";
    }
    if (begin >= START + WARMUP * 1000L || operation.equals("warmup-rejected")) {
      try {
        Files.writeString(OUTPUT.resolve("api.csv"),
            operation + "," + (now-begin) + "," + session.isFailed() + "," + now + "\n",
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    }
    return session;
  }

  private PopulationBuilder user(String role, String cookie, int index) {
    boolean comparison = role.equals("comparison");
    String question = comparison
        ? "Investigate yearly order counts, compare 2026 against 2025 in Asia/Kolkata."
        : "Count distinct orders with at least one item across all statuses.";
    var read = http(role + " final").get(API + "/#{id}?version=1")
        .check(status().is(200), jsonPath("$.type").is("TABLE"),
            jsonPath("$.progress.state").is("COMPLETED"));
    read = comparison
        ? read.check(jsonPath("$.rows[0][1]").is(System.getenv("YEAR_ONE")),
                     jsonPath("$.rows[1][1]").is(System.getenv("YEAR_TWO")),
                     jsonPath("$.investigation.findings.measured[0]").exists())
        : read.check(jsonPath("$.rows[0][0]").is(System.getenv("ORDER_COUNT")));
    var accepted = exec(session -> sample(session, role + "-accept"))
        .exec(sse(role + " progress").sseName("#{id}").get(API + "/#{id}/versions/1/events")
            .header("Connection", "close")
            .await(Duration.ofSeconds(100)).on(
                sse.checkMessage(role + " terminal")
                    .matching(substring("COMPLETED")).check(substring("COMPLETED"))))
        .exec(sse("close").sseName("#{id}").close())
        .exec(read)
        .exec(session -> sample(session, role));

    // Only the stress scenario allows overload. A generic 503 or missing record still fails.
    var rejected = exec(http("verify saved overload").get(API + "/#{rejectedId}?version=1")
        .check(status().is(200), jsonPath("$.progress.state").is("FAILED"),
            jsonPath("$.detail").is("Investigation queue is full. Retry later.")))
        .exec(session -> sample(session, "rejected"));

    var journey = exec(session -> session.remove("id").remove("rejectedId")
            .set("begin", System.currentTimeMillis()))
        .exec(http(role + " submission").post(API).asJson()
            .header("X-CSRF-TOKEN", "#{token}")
            .body(StringBody("{\"question\":\"" + question + "\"}"))
            .check(STRESS ? status().in(202, 503) : status().is(202),
                status().saveAs("status"), jsonPath("$.id").optional().saveAs("id"),
                jsonPath("$.conversationId").optional().saveAs("rejectedId")))
        .exitHereIfFailed()
        .doIfOrElse(session -> session.getInt("status") == 202).then(accepted).orElse(rejected)
        .exitHereIfFailed()
        .pause(2);
    return scenario(role + "-" + index)
        .exec(addCookie(Cookie("SESSION", cookie).withDomain("localhost").withPath("/")))
        .exec(http("session").get("/api/v1/me").check(status().is(200),
            jsonPath("$.csrfToken").saveAs("token")))
        .exitHereIfFailed()
        .during(Duration.ofSeconds(WARMUP + SECONDS), false).on(journey)
        .injectOpen(atOnceUsers(1));
  }

  public WorkspaceSimulation() throws Exception {
    var users = new ArrayList<PopulationBuilder>();
    for (String line : Files.readAllLines(OUTPUT.resolve("sessions"))) {
      String[] entry = line.split(" ", 2);
      users.add(user(entry[0], entry[1], users.size()));
    }
    setUp(users).protocols(http.baseUrl("http://localhost:28081").disableWarmUp())
        .assertions(global().failedRequests().count().is(0L));
  }

  @Override public void before() {
    try {
      START = System.currentTimeMillis(); Files.writeString(OUTPUT.resolve("ready"), Long.toString(START));
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
