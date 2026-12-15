package com.kivojenko.spring.forge.example.repository;

import com.kivojenko.spring.forge.example.ForgeExampleApplication;
import com.kivojenko.spring.forge.example.TestPostgresConfig;
import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.jpa.contract.persistence.StoredCountsAutoConfiguration;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Scheduled recounts of {@code @CountOf} under ShedLock; {@code springforge.yml} of the tests sets the durations. */
public class StoredCountsLockTest {
  private static final String MEMBERS = "CountOf_Club.numberOfMembers";

  /** Grants every lock except the held ones and remembers what was asked for. */
  static class RecordingLocks implements LockProvider {
    final List<LockConfiguration> asked = new CopyOnWriteArrayList<>();
    final Set<String> held = ConcurrentHashMap.newKeySet();

    @Override
    public Optional<SimpleLock> lock(LockConfiguration configuration) {
      asked.add(configuration);
      return held.contains(configuration.getName()) ? Optional.empty() : Optional.of(() -> {});
    }

    List<String> names() {
      return asked.stream().map(LockConfiguration::getName).distinct().sorted().toList();
    }
  }

  @TestConfiguration
  @EnableScheduling
  static class Recording {
    @Bean
    RecordingLocks locks() {
      return new RecordingLocks();
    }
  }

  @TestConfiguration
  @EnableScheduling
  static class Jdbc {
    @Bean
    LockProvider locks(JdbcTemplate jdbc) {
      jdbc.execute("CREATE TABLE IF NOT EXISTS shedlock (name VARCHAR(64) PRIMARY KEY, lock_until TIMESTAMP NOT NULL, "
          + "locked_at TIMESTAMP NOT NULL, locked_by VARCHAR(255) NOT NULL)");
      return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
          .withJdbcTemplate(jdbc).usingDbTime().build());
    }
  }

  abstract static class Scheduled extends WithPostgres {
    Long club;

    @BeforeEach
    void seed() {
      club = jdbcTemplate.queryForObject(
          "INSERT INTO clubs (name, number_of_hobbies) VALUES ('c', 5) RETURNING id", Long.class);
      jdbcTemplate.update("INSERT INTO club_members (club_id) VALUES (?)", club);
    }

    @AfterEach
    void deleteAll() {
      jdbcTemplate.execute("TRUNCATE clubs, club_members CASCADE");
    }

    Integer members() {
      return jdbcTemplate.queryForObject("SELECT number_of_members FROM clubs WHERE id = ?", Integer.class, club);
    }

    Integer hobbies() {
      return jdbcTemplate.queryForObject("SELECT number_of_hobbies FROM clubs WHERE id = ?", Integer.class, club);
    }
  }

  @Nested
  @Import(Recording.class)
  @SpringBootTest(properties = {"example.counts.cron=* * * * * *", "example.hobbies.cron=* * * * * *"})
  class Locked extends Scheduled {
    @Autowired RecordingLocks locks;

    @Test
    void aHeldLockSkipsOnlyItsCounts() throws Exception {
      locks.held.add(MEMBERS);
      Thread.sleep(1500);
      jdbcTemplate.update("UPDATE clubs SET number_of_hobbies = 5, number_of_members = NULL");
      Thread.sleep(2500);

      assertThat(members()).isNull();
      assertThat(hobbies()).isZero();
      assertThat(locks.names()).containsExactly(MEMBERS, "CountOf_Union.numberOfMembers", "hobbies");
      assertThat(locks.asked).allSatisfy(lock -> {
        assertThat(lock.getLockAtMostFor()).isEqualTo(Duration.ofMinutes(7));
        assertThat(lock.getLockAtLeastFor()).isEqualTo(Duration.ofSeconds(3));
      });

      locks.held.clear();
      Thread.sleep(2500);
      assertThat(members()).isEqualTo(1);
    }
  }

  @Nested
  @Import(Recording.class)
  @SpringBootTest(properties = {
      "example.counts.cron=* * * * * *", "example.hobbies.cron=* * * * * *", "example.hobbies.lock=" + MEMBERS,
      "springforge.counts.lock.at-most-for=PT1H"
  })
  class SameName extends Scheduled {
    @Autowired RecordingLocks locks;

    @Test
    void countsOfOneNameShareOneLock() throws Exception {
      Thread.sleep(3500);

      assertThat(members()).isEqualTo(1);
      assertThat(hobbies()).isZero();
      assertThat(locks.names()).containsExactly(MEMBERS, "CountOf_Union.numberOfMembers");
      var members = locks.asked.stream().filter(lock -> lock.getName().equals(MEMBERS)).count();
      assertThat(Math.abs(locks.asked.size() - 2 * members)).as("one lock per run").isLessThanOrEqualTo(1);
      assertThat(locks.asked.getFirst().getLockAtMostFor()).as("the property wins").isEqualTo(Duration.ofHours(1));
    }
  }

  @Nested
  @Import(Recording.class)
  @SpringBootTest(properties = {"example.counts.cron=* * * * * *", "springforge.counts.lock.enabled=false"})
  class Disabled extends Scheduled {
    @Autowired RecordingLocks locks;

    @Test
    void recountsWithoutLocks() throws Exception {
      Thread.sleep(2500);

      assertThat(members()).isEqualTo(1);
      assertThat(locks.asked).isEmpty();
    }
  }

  @Nested
  @Import(Jdbc.class)
  @SpringBootTest(properties = {"example.counts.cron=* * * * * *", "springforge.counts.lock.at-least-for=0s"})
  class WithDatabase extends Scheduled {

    @Test
    void anotherInstanceHoldsTheLock() throws Exception {
      Thread.sleep(1500);
      jdbcTemplate.update("INSERT INTO shedlock VALUES (?, timezone('utc', now()) + interval '1 hour', now(), 'other') "
          + "ON CONFLICT (name) DO UPDATE SET lock_until = excluded.lock_until, locked_by = 'other'", MEMBERS);
      Thread.sleep(300);
      jdbcTemplate.update("UPDATE clubs SET number_of_members = NULL");
      Thread.sleep(2500);
      assertThat(members()).isNull();

      jdbcTemplate.update("UPDATE shedlock SET lock_until = timezone('utc', now()) WHERE name = ?", MEMBERS);
      Thread.sleep(2500);
      assertThat(members()).isEqualTo(1);
    }
  }

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(StoredCountsAutoConfiguration.class));

  @Test
  void startsWithoutALockProvider() {
    runner.run(context -> assertThat(context).hasNotFailed());
    runner.withClassLoader(new FilteredClassLoader(LockProvider.class))
        .run(context -> assertThat(context).hasNotFailed());
  }

  @Test
  void requiredLocksNeedALockProvider() {
    var required = runner.withPropertyValues("springforge.counts.lock.enabled=true");
    required.run(context -> assertThat(context).getFailure().hasMessageContaining("LockProvider"));
    required.withClassLoader(new FilteredClassLoader(LockProvider.class)).run(context -> assertThat(context)
        .getFailure().rootCause().hasMessageContaining("ShedLock is not on the classpath"));
  }

  @Test
  void wrongDurationsFailTheStart() {
    runner.withBean(RecordingLocks.class).withPropertyValues("springforge.counts.lock.at-most-for=1s")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void aNameThatNeverGetsALockFailsTheStart() {
    var application = new SpringApplicationBuilder(ForgeExampleApplication.class, TestPostgresConfig.class, Recording.class);
    assertThatThrownBy(() -> application.run(
        "--server.port=0", "--example.hobbies.cron=0 0 0 * * *", "--example.hobbies.lock=" + "x".repeat(65)
    )).hasMessageContaining("set a shorter lockName in the @CountOf on Club.numberOfHobbies");
  }
}
