package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * La concurrence est forcée, pas espérée : une troisième connexion tient le verrou
 * jusqu'à ce que les deux requêtes attendent dessus, puis les libère.
 */
class ConcurrencyTest extends IntegrationTest {

    @Autowired DataSource dataSource;

    private static final String BALANCE_LOCK = """
            SELECT b.id FROM leave_balances b JOIN employees e ON e.id = b.employee_id
            WHERE e.matricule = 'M003' FOR UPDATE OF b""";
    private static final String REQUEST_LOCK = "SELECT id FROM leave_requests FOR UPDATE";

    private List<Integer> race(String lock, Callable<Reply> first, Callable<Reply> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            List<Future<Reply>> replies = new ArrayList<>();
            try (PreparedStatement statement = holder.prepareStatement(lock)) {
                statement.executeQuery();
                replies.add(pool.submit(first));
                replies.add(pool.submit(second));
                awaitBlocked(2);
            } finally {
                holder.commit();
                holder.setAutoCommit(true);
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Reply> reply : replies) {
                statuses.add(reply.get(30, TimeUnit.SECONDS).status());
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitBlocked(int expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'")
                .query(Integer.class).single() < expected) {
            assertThat(System.nanoTime()).as("les deux requêtes attendent le verrou").isLessThan(deadline);
            Thread.sleep(50);
        }
    }

    @Test
    void twoRequestsCannotSpendTheSameDays() throws Exception {
        String yasmine = token("yasmine@demo.test");

        // 18 jours disponibles, deux demandes de 10 jours ouvrables sur des périodes distinctes
        var statuses = race(BALANCE_LOCK,
                () -> submit(yasmine, "ANNUAL", "2027-09-06", "2027-09-17"),
                () -> submit(yasmine, "ANNUAL", "2027-10-04", "2027-10-15"));

        assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        assertThat(balance("M003")).isEqualTo("0/10");
        assertThat(jdbc.sql("SELECT count(*) FROM leave_requests").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM leave_balance_transactions").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void bothRequestsPassWhenTheBalanceCoversThem() throws Exception {
        String yasmine = token("yasmine@demo.test");

        var statuses = race(BALANCE_LOCK,
                () -> submit(yasmine, "ANNUAL", "2027-09-06", "2027-09-10"),
                () -> submit(yasmine, "ANNUAL", "2027-10-04", "2027-10-08"));

        assertThat(statuses).containsExactly(201, 201);
        assertThat(balance("M003")).isEqualTo("0/10");
    }

    @Test
    void aDoubleApprovalDebitsOnce() throws Exception {
        String karim = token("karim@demo.test");
        String salma = token("salma@demo.test");
        submit(token("yasmine@demo.test"), "ANNUAL", "2027-08-18", "2027-08-24");
        String approval = approvalFor(karim);
        create(karim, "/api/v1/approvals/" + approval + "/approve", null);

        Callable<Reply> approve = () -> create(salma, "/api/v1/approvals/" + approval + "/approve", null);
        var statuses = race(REQUEST_LOCK, approve, approve);

        assertThat(statuses).containsExactlyInAnyOrder(204, 409);
        assertThat(balance("M003")).isEqualTo("4/0");
    }

    @Test
    void cancellingDuringTheLastApprovalReturnsTheDays() throws Exception {
        String yasmine = token("yasmine@demo.test");
        String karim = token("karim@demo.test");
        String salma = token("salma@demo.test");
        String request = submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24").text("id");
        String approval = approvalFor(karim);
        create(karim, "/api/v1/approvals/" + approval + "/approve", null);

        race(REQUEST_LOCK,
                () -> create(salma, "/api/v1/approvals/" + approval + "/approve", null),
                () -> create(yasmine, "/api/v1/leave-requests/" + request + "/cancel", null));

        // quel que soit l'ordre, l'annulation l'emporte et aucun jour n'est perdu
        assertThat(balance("M003")).isEqualTo("0/0");
        assertThat(jdbc.sql("SELECT status FROM leave_requests").query(String.class).single()).isEqualTo("ANNULEE");
    }
}
