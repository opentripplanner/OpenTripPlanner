package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 酔いの計算に使う表（hops.csv と trip_pattern.csv）を読み込んで持っておくクラス。
 * <p>
 * 起動時に {@code -Dsickness.dir=フォルダ} を指定すると、そのフォルダから2つのCSVを読む。
 * 指定がなければ何もしない（酔いのコストは足されない）。
 * <p>
 * 便ごとに「1番目のバス停からの累積値」を持っておくので、
 * 乗ったバス停から降りたバス停までの合計は、引き算1回で出せる。
 */
public final class SicknessData {

  private static final Logger LOG = LoggerFactory.getLogger(SicknessData.class);
  private static volatile SicknessData instance;
  private static volatile boolean initialized = false;

  /** 1つの区間の並び（pattern）の累積値。配列の長さ = バス停の数。 */
  public record Cumulative(double[] distM, int[] curves, int[] signals) {
    public int numberOfStops() {
      return distM.length;
    }
  }

  private final Map<String, Cumulative> byTripId;

  private SicknessData(Map<String, Cumulative> byTripId) {
    this.byTripId = byTripId;
  }

  /** 表が読み込めていればそのデータ、なければ null を返す。 */
  @Nullable
  public static SicknessData instance() {
    if (!initialized) {
      synchronized (SicknessData.class) {
        if (!initialized) {
          instance = load(System.getProperty("sickness.dir"));
          initialized = true;
        }
      }
    }
    return instance;
  }

  @Nullable
  public Cumulative forTrip(String gtfsTripId) {
    return byTripId.get(gtfsTripId);
  }

  @Nullable
  private static SicknessData load(@Nullable String dir) {
    if (dir == null || dir.isBlank()) {
      LOG.info("sickness.dir が指定されていないので、酔いのコストは使いません。");
      return null;
    }
    try {
      Path hops = Path.of(dir, "hops.csv");
      Path tripPattern = Path.of(dir, "trip_pattern.csv");

      // pattern_id -> 区間の行（hop_index 順）
      Map<String, List<double[]>> hopsByPattern = new HashMap<>();
      try (BufferedReader r = Files.newBufferedReader(hops, StandardCharsets.UTF_8)) {
        String[] header = r.readLine().replace("﻿", "").split(",");
        int iPattern = col(header, "pattern_id");
        int iIndex = col(header, "hop_index");
        int iDist = col(header, "dist_m");
        int iCurve = col(header, "n_curve");
        int iSignal = col(header, "n_signal");
        String line;
        while ((line = r.readLine()) != null) {
          if (line.isBlank()) {
            continue;
          }
          String[] f = line.split(",");
          hopsByPattern
            .computeIfAbsent(f[iPattern], k -> new ArrayList<>())
            .add(new double[] {
              Integer.parseInt(f[iIndex]),
              Double.parseDouble(f[iDist]),
              Integer.parseInt(f[iCurve]),
              Integer.parseInt(f[iSignal]),
            });
        }
      }

      // pattern_id -> 累積値
      Map<String, Cumulative> cumByPattern = new HashMap<>();
      for (var e : hopsByPattern.entrySet()) {
        List<double[]> rows = e.getValue();
        rows.sort((a, b) -> Double.compare(a[0], b[0]));
        int n = rows.size() + 1;
        double[] dist = new double[n];
        int[] curves = new int[n];
        int[] signals = new int[n];
        for (int k = 0; k < rows.size(); k++) {
          dist[k + 1] = dist[k] + rows.get(k)[1];
          curves[k + 1] = curves[k] + (int) rows.get(k)[2];
          signals[k + 1] = signals[k] + (int) rows.get(k)[3];
        }
        cumByPattern.put(e.getKey(), new Cumulative(dist, curves, signals));
      }

      // trip_id -> 累積値
      Map<String, Cumulative> byTripId = new HashMap<>();
      try (BufferedReader r = Files.newBufferedReader(tripPattern, StandardCharsets.UTF_8)) {
        String[] header = r.readLine().replace("﻿", "").split(",");
        int iTrip = col(header, "trip_id");
        int iPattern = col(header, "pattern_id");
        String line;
        while ((line = r.readLine()) != null) {
          if (line.isBlank()) {
            continue;
          }
          String[] f = line.split(",");
          Cumulative c = cumByPattern.get(f[iPattern]);
          if (c != null) {
            byTripId.put(f[iTrip], c);
          }
        }
      }
      LOG.info(
        "酔いの表を読み込みました: 区間の並び {} 通り, 便 {} 本 ({})",
        cumByPattern.size(),
        byTripId.size(),
        dir
      );
      return new SicknessData(byTripId);
    } catch (IOException | RuntimeException e) {
      LOG.error("酔いの表を読み込めませんでした ({}): {}", dir, e.toString());
      return null;
    }
  }

  private static int col(String[] header, String name) {
    for (int i = 0; i < header.length; i++) {
      if (header[i].trim().equals(name)) {
        return i;
      }
    }
    throw new IllegalArgumentException("列が見つかりません: " + name);
  }
}
