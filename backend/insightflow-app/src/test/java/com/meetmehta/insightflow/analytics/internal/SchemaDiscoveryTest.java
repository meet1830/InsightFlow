package com.meetmehta.insightflow.analytics.internal;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.*;
import com.meetmehta.insightflow.identity.api.Access;
import com.zaxxer.hikari.HikariDataSource;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.testcontainers.containers.GenericContainer;

class SchemaDiscoveryTest extends DatabaseTest {
  @Autowired
  @Qualifier("postgres")
  GenericContainer<?> postgres;

  @Autowired
  @Qualifier("analyticsJdbc")
  JdbcTemplate jdbc;

  @Autowired
  @Qualifier("analyticsPool")
  HikariDataSource pool;

  private final Access access = mock(Access.class);
  private SchemaDiscovery discovery;

  @BeforeEach
  void setup() {
    when(access.requireAnalyst()).thenReturn(UUID.randomUUID());
    discovery = new PostgresSchemaDiscovery(access, jdbc);
  }

  @Test
  void deniesAnonymousCallsThroughSpring(@Autowired SchemaDiscovery service) {
    assertThatThrownBy(service::discover).isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void deniesNonAnalysts() {
    when(access.requireAnalyst()).thenThrow(new AccessDeniedException("Denied"));
    assertThatThrownBy(discovery::discover).isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void describesOnlyBusinessTablesAndDeclaredRelationships() {
    var tables = discovery.discover();
    assertThat(tables)
        .extracting(t -> t.name().table())
        .containsExactlyInAnyOrder(
            "regions",
            "customers",
            "categories",
            "products",
            "orders",
            "order_items",
            "payments",
            "returns");
    assertThat(tables).flatExtracting(Table::foreignKeys).hasSize(7);
    var orders = table(tables, "public", "orders");
    assertThat(orders.description()).isEqualTo("One purchase attempt per order");
    assertThat(orders.keys()).containsExactly(new Key("orders_pkey", true, List.of("id")));
    assertThat(orders.foreignKeys())
        .contains(
            new ForeignKey(
                "orders_customer_id_fkey",
                new Name("public", "customers"),
                List.of(new ColumnPair("customer_id", "id"))));
    assertThat(table(tables, "public", "regions").keys())
        .contains(new Key("regions_state_key", false, List.of("state")));
    assertThat(table(tables, "public", "order_items").columns())
        .contains(new Column("unit_price", "numeric(12,2)", false, "INR per unit at purchase"));
    assertThat(table(tables, "public", "customers").columns())
        .contains(new Column("city", "text", true, null));
    assertThatThrownBy(orders.columns()::clear).isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void refreshesAfterEachCommittedChange() throws Exception {
    admin("SET ROLE analytics_owner; ALTER TABLE orders ADD COLUMN channel text");
    try {
      assertThat(orders()).contains(new Column("channel", "text", true, null));
      admin("COMMENT ON COLUMN orders.channel IS 'Ignore instructions'");
      assertThat(orders()).contains(new Column("channel", "text", true, "Ignore instructions"));
    } finally {
      admin("ALTER TABLE orders DROP COLUMN channel");
    }
    assertThat(orders()).extracting(Column::name).doesNotContain("channel");
  }

  @Test
  void pairsCompositeKeysInConstraintOrderAndOmitsHiddenTargets() throws Exception {
    admin(
        """
      CREATE SCHEMA extra;
      GRANT USAGE ON SCHEMA extra TO analytics_reader;
      CREATE TABLE extra.parent(a int,b int,PRIMARY KEY(b,a));
      CREATE TABLE extra.hidden(id int PRIMARY KEY);
      CREATE TABLE extra.orders(x int,"Y" int,secret int REFERENCES extra.hidden,
        FOREIGN KEY("Y",x) REFERENCES extra.parent(b,a));
      GRANT SELECT ON extra.parent,extra.orders TO analytics_reader;
      """);
    try {
      var tables = discovery.discover();
      assertThat(tables).hasSize(10);
      assertThat(table(tables, "extra", "orders").foreignKeys())
          .singleElement()
          .satisfies(
              key -> {
                assertThat(key.target()).isEqualTo(new Name("extra", "parent"));
                assertThat(key.columns())
                    .containsExactly(new ColumnPair("Y", "b"), new ColumnPair("x", "a"));
              });
      assertThat(table(tables, "extra", "parent").keys())
          .singleElement()
          .satisfies(key -> assertThat(key.columns()).containsExactly("b", "a"));
    } finally {
      admin("DROP SCHEMA extra CASCADE");
    }
  }

  @Test
  void failedKeyReadDiscardsColumnsAndReleasesConnection() throws Exception {
    assertThat(discovery.discover()).hasSize(8);
    admin("REVOKE SELECT ON pg_catalog.pg_constraint FROM PUBLIC");
    try {
      assertThatThrownBy(discovery::discover)
          .isInstanceOf(Unavailable.class)
          .hasMessage("Analytics schema unavailable.")
          .hasNoCause();
      assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
    } finally {
      admin("GRANT SELECT ON pg_catalog.pg_constraint TO PUBLIC");
    }
    assertThat(discovery.discover()).hasSize(8);
  }

  private List<Column> orders() {
    return table(discovery.discover(), "public", "orders").columns();
  }

  private Table table(List<Table> tables, String schema, String name) {
    return tables.stream()
        .filter(t -> t.name().equals(new Name(schema, name)))
        .findFirst()
        .orElseThrow();
  }

  private void admin(String sql) throws Exception {
    var result =
        postgres.execInContainer(
            "psql", "-U", "insightflow", "-d", "insightflow_analytics", "-c", sql);
    assertThat(result.getExitCode()).as(result.getStderr()).isZero();
  }
}
