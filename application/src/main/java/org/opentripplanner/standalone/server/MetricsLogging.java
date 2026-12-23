package org.opentripplanner.standalone.server;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics;
import io.micrometer.core.instrument.binder.jvm.ExecutorServiceMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmCompilationMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmHeapPressureMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmInfoMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmThreadMetrics;
import io.micrometer.core.instrument.binder.logging.LogbackMetrics;
import io.micrometer.core.instrument.binder.system.FileDescriptorMetrics;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import io.micrometer.core.instrument.binder.system.UptimeMetrics;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.opentripplanner.core.framework.transaction.configure.StreetDomain;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueSummary;
import org.opentripplanner.raptor.RaptorServiceFactory;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepositorySnapshot;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferChangeMetrics;

/**
 * This class is responsible for wiring up various metrics to micrometer, which we use for
 * performance logging, through the Actuator API.
 */
@Singleton
public class MetricsLogging {

  @Inject
  public MetricsLogging(
    TransitRepository transitRepository,
    RepositoryHandle<
      TransitAlertRepositorySnapshot,
      TransitAlertRepository
    > transitAlertRepositoryHandle,
    @TransitDomain RepositoryRegistry transitRepositoryRegistry,
    RaptorServiceFactory<TripSchedule> raptorServiceFactory,
    DataImportIssueSummary issueSummary,
    @TransitDomain UpdateManager transitUpdateManager,
    @StreetDomain UpdateManager streetUpdateManager,
    RegularTransferCacheMetrics regularTransferCacheMetrics,
    RegularTransferChangeMetrics regularTransferChangeMetrics
  ) {
    new ClassLoaderMetrics().bindTo(Metrics.globalRegistry);
    new FileDescriptorMetrics().bindTo(Metrics.globalRegistry);
    new JvmCompilationMetrics().bindTo(Metrics.globalRegistry);
    new JvmGcMetrics().bindTo(Metrics.globalRegistry);
    new JvmHeapPressureMetrics().bindTo(Metrics.globalRegistry);
    new JvmInfoMetrics().bindTo(Metrics.globalRegistry);
    new JvmMemoryMetrics().bindTo(Metrics.globalRegistry);
    new JvmThreadMetrics().bindTo(Metrics.globalRegistry);
    new LogbackMetrics().bindTo(Metrics.globalRegistry);
    new ProcessorMetrics().bindTo(Metrics.globalRegistry);
    new UptimeMetrics().bindTo(Metrics.globalRegistry);
    if (OTPFeature.AlertMetrics.isOn()) {
      new AlertMetrics(transitRepositoryRegistry, transitAlertRepositoryHandle).bindTo(
        Metrics.globalRegistry
      );
    }

    new RegularTransferCacheMeterBinder(
      regularTransferCacheMetrics,
      "raptorTransfersCache",
      List.of(Tag.of("cache", "raptorTransfers"))
    ).bindTo(Metrics.globalRegistry);
    // Micrometer only holds a weak reference to the counters, they are owned by the transfer
    // repository for the life of the application
    FunctionCounter.builder(
      "transfers.changes.prepared.again",
      regularTransferChangeMetrics,
      RegularTransferChangeMetrics::preparedAgainCount
    )
      .description(
        "Changes of the transfers prepared again on the writer thread, because the transfers or " +
          "the closed facilities changed since they were prepared"
      )
      .register(Metrics.globalRegistry);
    new ExecutorServiceMetrics(
      ForkJoinPool.commonPool(),
      "commonPool",
      List.of(Tag.of("pool", "commonPool"))
    ).bindTo(Metrics.globalRegistry);

    if (transitRepository.getUpdaterManager() != null) {
      new ExecutorServiceMetrics(
        transitRepository.getUpdaterManager().getPollingUpdaterPool(),
        "pollingGraphUpdaters",
        List.of(Tag.of("pool", "pollingGraphUpdaters"))
      ).bindTo(Metrics.globalRegistry);

      new ExecutorServiceMetrics(
        transitRepository.getUpdaterManager().getNonPollingUpdaterPool(),
        "nonPollingGraphUpdaters",
        List.of(Tag.of("pool", "nonPollingGraphUpdaters"))
      ).bindTo(Metrics.globalRegistry);
    }

    new ExecutorServiceMetrics(
      transitUpdateManager.writerThreadExecutor(),
      "transitUpdateScheduler",
      List.of(Tag.of("pool", "transitUpdateScheduler"))
    ).bindTo(Metrics.globalRegistry);

    new ExecutorServiceMetrics(
      streetUpdateManager.writerThreadExecutor(),
      "streetUpdateScheduler",
      List.of(Tag.of("pool", "streetUpdateScheduler"))
    ).bindTo(Metrics.globalRegistry);

    if (raptorServiceFactory.isMultiThreaded()) {
      new ExecutorServiceMetrics(
        raptorServiceFactory.threadPool(),
        "raptorHeuristics",
        List.of(Tag.of("pool", "raptorHeuristics"))
      ).bindTo(Metrics.globalRegistry);
    }

    new GraphBuildIssueMeterBinder(issueSummary).bindTo(Metrics.globalRegistry);
  }
}
