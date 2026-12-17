package com.kivojenko.spring.forge.example.job;

import com.kivojenko.spring.forge.example.WithPostgres;
import com.kivojenko.spring.forge.job.ForgeJob;
import com.kivojenko.spring.forge.job.ForgeJobGroup;
import com.kivojenko.spring.forge.job.ForgeJobs;
import com.kivojenko.spring.forge.job.ForgeJobsAutoConfiguration;
import com.kivojenko.spring.forge.job.JobWrapper;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code @ForgeJob} methods on schedule, by request and called directly. */
public class ForgeJobTest {
  static final List<String> EVENTS = new CopyOnWriteArrayList<>();

  static class Locks implements LockProvider {
    final List<LockConfiguration> asked = new CopyOnWriteArrayList<>();
    final Set<String> held = ConcurrentHashMap.newKeySet();

    @Override
    public Optional<SimpleLock> lock(LockConfiguration configuration) {
      asked.add(configuration);
      if (held.contains(configuration.getName())) {
        return Optional.empty();
      }
      EVENTS.add("lock " + TransactionSynchronizationManager.isActualTransactionActive());
      return Optional.of(() -> EVENTS.add("unlock"));
    }
  }

  @ForgeJobGroup("/stock/")
  public static class StockJob {
    @ForgeJob(cron = "0 0 2 * * *")
    public void second() {
      EVENTS.add("second");
    }

    @ForgeJob(cron = "0 0 1 * * *", path = "one", lockName = "${example.lock:first}", lockAtMostFor = "${example.most:PT3H}")
    @Transactional
    public void first() {
      EVENTS.add("first " + TransactionSynchronizationManager.isActualTransactionActive());
    }

    @ForgeJob(cron = "-", name = "By hand")
    void onlyByHand() {
      EVENTS.add("hand");
    }
  }

  static class OtherJob {
    static CountDownLatch release = new CountDownLatch(0);

    @ForgeJob(cron = "* * * * * *")
    public void everySecondSLE() {
      EVENTS.add("tick");
    }

    @ForgeJob(cron = "-", path = "slow", background = true)
    public void slow() throws InterruptedException {
      release.await(5, TimeUnit.SECONDS);
      EVENTS.add("slow");
    }

    @ForgeJob(cron = "-", path = "failing")
    public void failing() throws IOException {
      throw new IOException("no disk");
    }
  }

  @TestConfiguration
  static class Jobs {
    @Bean StockJob stockJob() { return new StockJob(); }
    @Bean OtherJob otherJob() { return new OtherJob(); }
    @Bean Locks locks() { return new Locks(); }
  }

  @TestConfiguration
  @EnableScheduling
  static class Scheduling {}

  @TestConfiguration
  static class Wrapping {
    @Bean
    JobWrapper wrapper() {
      return (name, work) -> {
        EVENTS.add("> " + name);
        try {
          work.run();
        } finally {
          EVENTS.add("<");
        }
      };
    }
  }

  @Nested
  @Import({Jobs.class, Wrapping.class})
  @SpringBootTest(properties = "springforge.jobs.path=/jobs/")
  class Requested extends WithPostgres {
    @Autowired Locks locks;
    @Autowired StockJob stock;
    @Autowired OtherJob other;
    @Autowired ForgeJobs jobs;

    @BeforeEach
    void clear() {
      EVENTS.clear();
      locks.asked.clear();
      locks.held.clear();
    }

    @Test
    void theTransactionIsInsideTheWrapperAndTheLock() throws Exception {
      mockMvc.perform(post("/jobs/stock/one")).andExpect(status().isOk());

      assertThat(EVENTS).containsExactly("lock false", "> First", "first true", "<", "unlock");
      assertThat(locks.asked).singleElement().satisfies(lock -> {
        assertThat(lock.getName()).isEqualTo("first");
        assertThat(lock.getLockAtMostFor()).isEqualTo(Duration.ofHours(3));
        assertThat(lock.getLockAtLeastFor()).isZero();
      });
    }

    @Test
    void aGroupRunsInTheOrderOfItsSchedules() throws Exception {
      mockMvc.perform(post("/jobs/stock")).andExpect(status().isOk());

      assertThat(EVENTS).filteredOn(event -> event.startsWith(">")).containsExactly("> First", "> Second", "> By hand");
      assertThat(locks.asked).extracting(LockConfiguration::getName)
          .containsExactly("first", "StockJob_second", "StockJob_onlyByHand");
      assertThat(locks.asked.getLast().getLockAtMostFor()).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void aHeldLockSkipsTheJob() throws Exception {
      locks.held.add("first");
      mockMvc.perform(post("/jobs/stock")).andExpect(status().isOk());
      stock.first();

      assertThat(EVENTS).doesNotContain("first true", "> First").contains("second", "hand");
    }

    @Test
    void directCallsAreLockedToo() {
      stock.second();
      assertThat(EVENTS).containsExactly("lock false", "> Second", "second", "<", "unlock");
    }

    @Test
    void backgroundJobsAnswerAtOnce() throws Exception {
      OtherJob.release = new CountDownLatch(1);
      mockMvc.perform(post("/jobs/slow")).andExpect(status().isAccepted());
      assertThat(EVENTS).doesNotContain("slow");

      OtherJob.release.countDown();
      for (int i = 0; i < 50 && !EVENTS.contains("unlock"); i++) Thread.sleep(50);
      assertThat(EVENTS).containsExactly("lock false", "> Slow", "slow", "<", "unlock");
    }

    @Test
    void failuresReachTheCallerAndFreeTheLock() {
      assertThatThrownBy(other::failing).isInstanceOf(IOException.class).hasMessage("no disk");
      assertThatThrownBy(() -> mockMvc.perform(post("/jobs/failing"))).hasRootCauseMessage("no disk");
      assertThat(EVENTS).containsExactly("lock false", "> Failing", "<", "unlock", "lock false", "> Failing", "<", "unlock");
    }

    @Test
    void nothingElseIsServed() throws Exception {
      mockMvc.perform(get("/jobs/stock/one")).andExpect(status().isMethodNotAllowed());
      mockMvc.perform(post("/jobs/everySecondSLE")).andExpect(status().isNotFound());
      mockMvc.perform(post("/jobs")).andExpect(status().isNotFound());
      mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
      assertThatThrownBy(() -> jobs.run("nothing")).isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("stock/one");
      assertThat(EVENTS).isEmpty();
    }
  }

  @Nested
  @Import({Jobs.class, Scheduling.class, Wrapping.class})
  @SpringBootTest(properties = "springforge.jobs.lock.name={class}_{method}Lock")
  class Scheduled extends WithPostgres {
    @Autowired Locks locks;

    @Test
    void runsOnScheduleAndHasNoEndpointsUnlessAskedFor() throws Exception {
      EVENTS.clear();
      Thread.sleep(2500);
      assertThat(EVENTS).contains("> Every second SLE", "tick").doesNotContain("first true", "second", "hand");
      assertThat(locks.asked).extracting(LockConfiguration::getName).contains("OtherJob_everySecondSLELock");

      locks.held.add("OtherJob_everySecondSLELock");
      Thread.sleep(300);
      EVENTS.clear();
      Thread.sleep(2000);
      assertThat(EVENTS).doesNotContain("tick");
      mockMvc.perform(post("/stock/one")).andExpect(status().isNotFound());
      mockMvc.perform(post("/jobs/stock/one")).andExpect(status().isNotFound());
    }
  }

  static class Inherited {
    @ForgeJob(cron = "-", path = "a")
    public void run() {
      EVENTS.add(getClass().getSimpleName());
    }
  }

  @ForgeJobGroup("left")
  static class Left extends Inherited {}

  @ForgeJobGroup("right")
  static class Right extends Inherited {}

  static class SamePath {
    @ForgeJob(cron = "-", path = "left/a")
    public void clash() {}
  }

  static class WithArgument {
    @ForgeJob(cron = "-")
    public void run(String argument) {}
  }

  static class LongLock {
    @ForgeJob(cron = "-", lockName = "x123456789x123456789x123456789x123456789x123456789x123456789xxxxx")
    public void run() {}
  }

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(ForgeJobsAutoConfiguration.class));

  @Test
  void aJobInheritedByTwoClassesIsOneOfEach() {
    runner.withBean(Left.class).withBean(Right.class).withBean(Locks.class).run(context -> {
      EVENTS.clear();
      context.getBean(ForgeJobs.class).run("right/a");
      assertThat(EVENTS).contains("Right").doesNotContain("Left");
      assertThat(context.getBean(Locks.class).asked).extracting(LockConfiguration::getName).containsExactly("Right_run");
    });
  }

  @Test
  void runsWithoutShedLock() {
    var withJobs = runner.withBean(StockJob.class);
    withJobs.withClassLoader(new FilteredClassLoader(LockProvider.class)).run(context -> {
      EVENTS.clear();
      context.getBean(ForgeJobs.class).run("stock/second");
      assertThat(EVENTS).containsExactly("second");
    });
    withJobs.withPropertyValues("springforge.jobs.lock.enabled=true")
        .run(context -> assertThat(context).getFailure().hasMessageContaining("LockProvider"));
    withJobs.withBean(Locks.class).withPropertyValues("springforge.jobs.lock.enabled=false").run(context -> {
      context.getBean(StockJob.class).second();
      assertThat(context.getBean(Locks.class).asked).isEmpty();
    });
  }

  @Test
  void mistakesFailTheStart() {
    runner.withBean(Left.class).withBean(SamePath.class)
        .run(context -> assertThat(context).getFailure().hasMessageContaining("have the job path left/a"));
    runner.withBean(WithArgument.class)
        .run(context -> assertThat(context).getFailure().hasMessageContaining("no parameters"));
    runner.withBean(LongLock.class).withBean(Locks.class)
        .run(context -> assertThat(context).getFailure().hasMessageContaining("set a shorter lockName"));
    runner.withBean(StockJob.class).withPropertyValues("example.most=soon")
        .run(context -> assertThat(context).getFailure().hasMessageContaining("StockJob.first"));
  }
}
