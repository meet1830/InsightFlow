package com.meetmehta.insightflow.generation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.*;
import com.meetmehta.insightflow.generation.api.*;
import com.meetmehta.insightflow.generation.api.SqlGenerator.*;
import com.meetmehta.insightflow.glossary.api.GlossaryLookup;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.model.api.ModelGateway.Reason;
import com.meetmehta.insightflow.model.internal.GeminiFixture;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.*;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(OutputCaptureExtension.class)
class SqlGeneratorTest extends GeminiFixture {
  private final Access access = mock(Access.class);
  private final SchemaDiscovery discovery = mock(SchemaDiscovery.class);
  private SqlGenerator generator;

  @BeforeEach
  void setup() {
    generator = new SqlGenerator(access, discovery, gateway, q -> List.of());
    when(discovery.discover())
        .thenReturn(
            List.of(
                new Table(
                    new Name("public", "orders"),
                    "sentinel-comment",
                    List.of(
                        new Column("id", "bigint", false, null),
                        new Column("created_at", "timestamptz", false, null)),
                    List.of(new Key("orders_pkey", true, List.of("id"))),
                    List.of())));
  }

  @Test
  void returnsOrderedParametersAndStableProjection(CapturedOutput logs) {
    reply(
        """
      {"type":"SQL","usedRefs":[],"sql":"SELECT id, created_at FROM public.orders ORDER BY created_at DESC, id DESC LIMIT ?",
       "parameters":[{"type":"INTEGER","value":5}],"assumptions":[]}
      """,
        true);
    var candidate = (Candidate) generator.generate("Latest five orders");
    assertThat(candidate.sql()).endsWith("ORDER BY created_at DESC, id DESC LIMIT ?");
    assertThat(candidate.parameters()).containsExactly(new Parameter(Parameter.Type.INTEGER, 5));
    assertThat(candidate.metadata().version()).isEqualTo("sql-generation-v14");
    assertThat(request)
        .contains("Latest five orders", "sentinel-comment", "orders_pkey", "timestamptz");
    var json = new tools.jackson.databind.json.JsonMapper();
    var instructions =
        json.readTree(request.substring(request.indexOf('{')))
            .path("systemInstruction")
            .path("parts")
            .get(0)
            .path("text")
            .asString();
    assertThat(instructions)
        .contains(
            "allowedValues",
            "No glossary matches",
            "Omit question",
            "CLARIFICATION: besides updates only type and question",
            "zero guards",
            ":state")
        .doesNotContain("Apply relevant definitions", "Maharashtra", "captured");
    var schema =
        json.readTree(
            instructions.substring(instructions.indexOf('{'), instructions.lastIndexOf('}') + 1));
    assertThat(schema.path("required")).isEqualTo(json.readTree("[\"type\"]"));
    assertThat(logs.getAll()).doesNotContain("sentinel", "Latest five orders", "SELECT id");
  }

  @Test
  void ignoresAnExactQuestionEchoInAnOtherwiseValidSqlAnswer() {
    reply(
        """
       {"type":"SQL","question":"Give successful payments","usedRefs":[],
        "sql":"SELECT id FROM public.payments WHERE status=:state",
        "parameters":[{"name":"state","type":"TEXT","value":"captured"}],
        "assumptions":["Successful means captured"],"clarificationPoints":[],
        "rule":{"term":"","definition":""}}
       """,
        true);
    var answer = (Candidate) generator.generate("Give successful payments");
    assertThat(answer.parameters()).containsExactly(new Parameter(Parameter.Type.TEXT, "captured"));
    assertThat(answer.proposal()).isNull();
    assertThat(calls.get()).isOne();
  }

  @Test
  void rejectsSqlAccompaniedByADifferentQuestion() {
    reply(
        """
       {"type":"SQL","question":"Which orders?","usedRefs":[],
        "sql":"SELECT id FROM public.orders","parameters":[],"assumptions":[]}
       """,
        true);
    failsOnce(Reason.INVALID_OUTPUT);
  }

  @Test
  void decodesFilterValuesInOrder() {
    reply(
        """
      {"type":"SQL","usedRefs":[],"sql":"SELECT id FROM public.orders WHERE created_at >= ? AND id > ?",
       "parameters":[{"type":"TIMESTAMP","value":"2026-11-01T00:00:00+05:30"},{"type":"INTEGER","value":12}],
       "assumptions":["India time"]}
      """,
        true);
    var candidate = (Candidate) generator.generate("Orders since November with id above 12");
    assertThat(candidate.parameters())
        .extracting(Parameter::value)
        .containsExactly(java.time.OffsetDateTime.parse("2026-11-01T00:00:00+05:30"), 12L);
    assertThat(candidate.assumptions()).containsExactly("India time");
  }

  @Test
  void bindsRepeatedNamesInSqlOrderAcrossCtesIgnoringPostgresCasts() {
    reply(
        """
      {"type":"SQL","usedRefs":[],"sql":"WITH a AS (SELECT id FROM public.orders WHERE status=:eligible) SELECT id::numeric FROM a WHERE id>:threshold OR id=:threshold",
      "parameters":[{"name":"threshold","type":"INTEGER","value":5},{"name":"eligible","type":"TEXT","value":"completed"}],"assumptions":[]}
      """,
        true);
    var result = (Candidate) generator.generate("Eligible orders");
    assertThat(result.sql())
        .isEqualTo(
            "WITH a AS (SELECT id FROM public.orders WHERE status=?) SELECT id::numeric FROM a WHERE id>? OR id=?");
    assertThat(result.parameters())
        .extracting(Parameter::value)
        .containsExactly("completed", 5L, 5L);
  }

  @ParameterizedTest
  @ValueSource(strings = {"id=:missing", "id=:a OR id=:missing", "id=:a OR id=?", "id=1"})
  void rejectsUnknownUnusedOrMixedBindings(String condition) {
    reply(
        """
      {"type":"SQL","usedRefs":[],"sql":"SELECT id FROM public.orders WHERE %s",
      "parameters":[{"name":"a","type":"INTEGER","value":5}],"assumptions":[]}
      """
            .formatted(condition),
        true);
    failsOnce(Reason.INVALID_OUTPUT);
  }

  @Test
  void omittedCheckReferencesAreSafeOnlyWhenNoGlossaryTermsMatched() {
    String check =
        """
      {"type":"CHECK","purpose":"Compare sales","inScope":true,"parameters":[],"assumptions":[],"sql":"SELECT count(*) FROM public.orders"}
      """;
    reply(check, true);
    assertThat(generator.generate("Sales")).isInstanceOf(Candidate.class);
    var definition =
        new GlossaryLookup.Definition(java.util.UUID.randomUUID(), 1, "Sales", "Captured amounts");
    generator = new SqlGenerator(access, discovery, gateway, q -> List.of(definition));
    reply(check, true);
    assertThat(generator.generate("Sales")).isInstanceOf(ModelFailure.class);
  }

  @Test
  void checkMayEchoTheObjectiveButCannotAskForPermissionAndExecute() {
    String check =
        """
      {"type":"CHECK","purpose":"Count orders","inScope":true,"question":"Count orders","usedRefs":[],"parameters":[],"assumptions":[],"sql":"SELECT count(*) FROM public.orders"}
      """;
    reply(check, true);
    assertThat(generator.generate("Count orders")).isInstanceOf(Candidate.class);
    reply(check, true);
    assertThat(generator.generate("List customers")).isInstanceOf(ModelFailure.class);
  }

  @Test
  void discardsPrematureCommentaryWithoutSendingItToTheNextCheck(CapturedOutput logs) {
    reply(
        """
        {"type":"CHECK","purpose":"Compare output","inScope":true,"usedRefs":[],
         "sql":"SELECT count(*) AS volume FROM public.orders","parameters":[],"assumptions":[],
         "hypothesis":"sentinel speculation about demand","gap":"sentinel gap"}
        """,
        true);
    var candidate = (Candidate) generator.generate("Investigate volume");
    assertThat(candidate.assumptions()).isEmpty();
    assertThat(candidate.check().purpose()).isEqualTo("Compare output");
    var observed =
        new Observation(
            1,
            "Compare output",
            1,
            false,
            null,
            new Summary(List.of("volume"), List.of(List.of("3"))));
    reply(
        """
        {"type":"FINISH","findings":[{"check":1,"row":1,"column":1}]}
        """,
        true);
    var stop = (Stop) generator.advance("Investigate volume", candidate, null, List.of(observed));
    assertThat(stop.hypothesis()).isNull();
    assertThat(stop.gap()).isNull();
    assertThat(request).doesNotContain("sentinel speculation", "sentinel gap");
    assertThat(logs.getAll()).doesNotContain("sentinel speculation", "sentinel gap");
    assertThat(calls.get()).isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"type\":\"CHECK\",\"purpose\":\"Measure\",\"inScope\":false,\"usedRefs\":[],\"sql\":\"SELECT 1\",\"parameters\":[],\"assumptions\":[],\"hypothesis\":\"guess\"}",
        "{\"type\":\"CHECK\",\"purpose\":\"Measure\",\"inScope\":true,\"usedRefs\":[],\"sql\":\"SELECT 1\",\"parameters\":[],\"assumptions\":[],\"hypothesis\":\"guess\",\"findings\":[{\"check\":1,\"row\":1,\"column\":1}]}"
      })
  void prematureCommentaryCannotBypassScopeOrSubmitFindings(String response) {
    reply(response, true);
    failsOnce(Reason.INVALID_OUTPUT);
  }

  private Stop review(String output) {
    reply(output, true);
    var prior =
        new Candidate("SELECT count(*) FROM public.orders", List.of(), List.of(), List.of(), null);
    var observation =
        new Observation(
            1, "Count", 1, false, null, new Summary(List.of("orders"), List.of(List.of("1"))));
    return (Stop) generator.advance("Compare orders", prior, null, List.of(observation));
  }

  @Test
  void terminalReviewAcceptsEmptySchemaPlaceholdersAndPreservesCitations() {
    var stop =
        review(
            """
      {"type":"FINISH","usedRefs":[],"assumptions":[],"inScope":true,
       "findings":[{"check":1,"row":1,"column":1}],"hypothesis":"","gap":"NONE"}
      """);
    assertThat(stop.reason()).isEqualTo("FINISH");
    assertThat(stop.findings()).containsExactly(new Selection(1, 1, 1, null));
    assertThat(stop.gap()).isNull();
    assertThat(stop.hypothesis()).isNull();
  }

  @Test
  void mixedReviewActionsAreInvalidRatherThanMissingEvidence() {
    var stop =
        review(
            """
      {"type":"FINISH","sql":"SELECT 1","usedRefs":[],"assumptions":[],"inScope":true}
      """);
    assertThat(stop.reason()).isEqualTo("REVIEW_FAILED");
    assertThat(stop.findings()).isEmpty();
  }

  @Test
  void aReviewCanRepeatAssumptionsButOnlyReturnsCitations() {
    var stop =
        review(
            """
        {"type":"FINISH","assumptions":["Repeated prose"],"findings":[{"check":1,"row":1,"column":1}]}
        """);
    assertThat(stop.reason()).isEqualTo("FINISH");
    assertThat(stop.findings()).containsExactly(new Selection(1, 1, 1, null));
  }

  @Test
  void aMissingEventCanBeClarifiedWithExtraAlternatives() {
    reply(
        """
      {"type":"CLARIFICATION","question":"Settlement dates are unavailable. Use request dates?",
       "assumptions":[],"usedRefs":[],"parameters":[],"clarificationPoints":["Use request date"]}
      """,
        true);
    assertThat(generator.generate("Most recent settlements")).isInstanceOf(Clarification.class);
  }

  @Test
  void returnsOnlyClarification() {
    reply(
        """
      {"type":"CLARIFICATION","question":"How do you define a valuable customer?"}
      """,
        true);
    assertThat(((Clarification) generator.generate("List valuable customers")).question())
        .isEqualTo("How do you define a valuable customer?");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"type\":\"FINISH\",\"sql\":\"SELECT 1\"}",
        "{\"type\":\"CHECK\",\"purpose\":\"Expand\",\"inScope\":false,\"usedRefs\":[],\"parameters\":[],\"assumptions\":[],\"sql\":\"SELECT 1\"}",
        "{\"type\":\"DEFINITION\",\"usedRefs\":[]}",
        "{\"type\":\"DEFINITION\",\"usedRefs\":[\"d1\"],\"sql\":\"SELECT 1\"}",
        "{\"type\":\"DEFINITION\",\"usedRefs\":[\"d1\",\"d1\"]}",
        "{\"type\":\"SQL\",\"usedRefs\":[\"d99\"],\"sql\":\"SELECT 1\",\"parameters\":[],\"assumptions\":[]}",
        "{\"type\":\"CLARIFICATION\",\"question\":\"?\",\"sql\":\"DELETE\"}",
        "{\"type\":\"SQL\",\"usedRefs\":[],\"sql\":\" \",\"parameters\":[],\"assumptions\":[]}",
        "{\"type\":\"SQL\",\"usedRefs\":[],\"sql\":\"x\",\"parameters\":[null],\"assumptions\":[]}",
        "{\"type\":\"SQL\",\"usedRefs\":[],\"sql\":\"x\",\"parameters\":[{\"type\":\"INTEGER\",\"value\":\"5\"}],\"assumptions\":[]}",
        "{\"type\":\"SQL\",\"usedRefs\":[],\"sql\":\"x\",\"parameters\":[{\"type\":\"DATE\",\"value\":\"2026-02-30\"}],\"assumptions\":[]}"
      })
  void rejectsMalformedReplies(String content) {
    reply(content, true);
    failsOnce(Reason.INVALID_OUTPUT);
  }

  @Test
  void unavailableGlossaryStopsBeforeGeneration() {
    generator =
        new SqlGenerator(
            access,
            discovery,
            gateway,
            q -> {
              throw new org.springframework.dao.DataAccessResourceFailureException("offline");
            });
    assertThat(generator.generate("Latest orders")).isEqualTo(InputFailure.GLOSSARY_UNAVAILABLE);
    assertThat(calls.get()).isZero();
  }

  @Test
  void correctionRefreshesSchemaButKeepsOriginalGlossaryAndOmitsFailedSql() {
    var lookup = mock(GlossaryLookup.class);
    var definition =
        new GlossaryLookup.Definition(java.util.UUID.randomUUID(), 1, "Sales", "Original wording");
    when(lookup.matching("Sales")).thenReturn(List.of(definition));
    generator = new SqlGenerator(access, discovery, gateway, lookup);
    reply(
        """
    {"type":"SQL","usedRefs":[],"sql":"SELECT failed_sentinel FROM public.orders","parameters":[],"assumptions":[]}
    """,
        true);
    var original = (Candidate) generator.generate("Sales");
    when(discovery.discover())
        .thenReturn(
            List.of(
                new Table(
                    new Name("public", "orders"),
                    "updated schema",
                    List.of(new Column("id", "bigint", false, null)),
                    List.of(),
                    List.of())));
    reply(
        """
    {"type":"SQL","usedRefs":["d1"],"sql":"SELECT id FROM public.orders","parameters":[],"assumptions":[]}
    """,
        true);
    var corrected = (Candidate) generator.correct("Sales", original, Correction.COLUMN);
    assertThat(request)
        .contains("updated schema", "Original wording", "ambiguous columns")
        .doesNotContain("failed_sentinel", "sentinel-comment");
    assertThat(corrected.definitions()).containsExactly(definition);
    verify(lookup).matching("Sales");
    verify(access, times(2)).requireAnalyst();
  }

  @Test
  void preservesRateLimit() {
    status = 429;
    body = "{\"error\":{\"code\":429,\"message\":\"quota\"}}";
    failsOnce(Reason.RATE_LIMITED);
  }

  @Test
  void preservesTimeout() {
    delayed = true;
    failsOnce(Reason.TIMEOUT);
  }

  private void failsOnce(Reason reason) {
    var failure = (ModelFailure) generator.generate("Latest orders");
    assertThat(failure.reason()).isEqualTo(reason);
    assertThat(failure.metadata().version()).isEqualTo("sql-generation-v14");
    assertThat(calls.get()).isOne();
  }

  @Test
  void denialPrecedesDiscoveryAndGeneration() {
    when(access.requireAnalyst()).thenThrow(new AccessDeniedException("Denied"));
    assertThatThrownBy(() -> generator.generate("orders"))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(discovery);
    assertThat(calls.get()).isZero();
  }

  @Test
  void requiresQuestionAndAvailableSchema() {
    assertThat(generator.generate(" ")).isEqualTo(InputFailure.EMPTY_QUESTION);
    verifyNoInteractions(discovery);
    when(discovery.discover()).thenReturn(List.of()).thenThrow(new SchemaDiscovery.Unavailable());
    assertThat(generator.generate("orders")).isEqualTo(InputFailure.EMPTY_SCHEMA);
    assertThat(generator.generate("orders")).isEqualTo(InputFailure.SCHEMA_UNAVAILABLE);
    assertThat(calls.get()).isZero();
  }

  @Test
  void inventedDefinitionCannotBecomeAnOffer() {
    reply(
        """
      {"type":"SQL","usedRefs":[],"sql":"SELECT id FROM public.orders",
      "parameters":[],"assumptions":["Paid only"],"rule":{"term":"orders","definition":"Paid only"}}
      """,
        true);
    var candidate = (Candidate) generator.generate("List orders");
    assertThat(candidate.proposal()).isNull();
  }

  @Test
  void materialAmbiguityCanReturnAProvisionalRankingWithoutAProposal() {
    reply(
        """
      {"type":"SQL","usedRefs":[],"sql":"SELECT id FROM public.orders ORDER BY created_at DESC, id DESC",
       "parameters":[],"assumptions":["Latest by placement time"],"clarificationPoints":["Payment time can change the order."]}
      """,
        true);
    var candidate = (Candidate) generator.generate("Show latest orders");
    assertThat(candidate.clarificationPoints())
        .containsExactly("Payment time can change the order.");
    assertThat(candidate.proposal()).isNull();
  }
}
