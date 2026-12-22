package com.eteks.sweethome3d.swing;

import java.awt.*;
import javax.swing.*;
import com.eteks.sweethome3d.VideoCheckpoint.Settings;
import com.eteks.sweethome3d.j3d.*;
import com.eteks.sweethome3d.model.UserPreferences;

/** Time and resource displays keep ticking even when one sample takes minutes. */
final class VideoProgressPanel extends JPanel {
  private final UserPreferences prefs;
  private final JProgressBar bar = new JProgressBar(0, 10000);
  private final JLabel title = new JLabel(" "), stage = new JLabel(" "), times = new JLabel(" "),
      usage = new JLabel(" "), warning = new JLabel(" ");
  private final JButton pause, retry;
  private final Timer timer = new Timer(350, e -> refresh());
  private final WorkerMetrics editor = new WorkerMetrics(ProcessHandle.current(), false);
  private volatile RenderJob job;
  private volatile Settings settings;
  private volatile int done, first;
  private volatile String phase;
  private long tick, elapsed, frameStart, cpuTick;
  private int lastDone;
  private long estimateTime, lastEstimate;
  private double lastFraction;
  private boolean stopping, requested;

  VideoProgressPanel(UserPreferences prefs, Font font) {
    super(new BorderLayout(8, 3));
    this.prefs = prefs;
    var labels = new JPanel(new GridLayout(0, 1, 0, 1));
    for (JLabel label : new JLabel[] {title, stage, times, usage, warning}) {
      label.setFont(font);
      labels.add(label);
    }
    usage.setToolTipText(text("meters"));
    add(labels);
    bar.setStringPainted(false);
    add(bar, BorderLayout.NORTH);
    var buttons = new JPanel(new GridLayout(0, 1, 0, 3));
    pause = new JButton(text("pause"));
    pause.addActionListener(e -> {
      var job = this.job;
      if (job == null || stopping) return;
      requested = !requested;
      job.pause(requested);
      refresh();
    });
    retry = new JButton(text("retry"));
    retry.addActionListener(e -> {
      var job = this.job;
      if (job != null && !requested && !stopping) job.retryFrame();
    });
    buttons.add(pause);
    buttons.add(retry);
    var side = new JPanel(new BorderLayout());
    side.add(buttons, BorderLayout.NORTH);
    add(side, BorderLayout.LINE_END);
    // Reserve the warning row before the dialog is packed.
    setPreferredSize(new Dimension(420, super.getPreferredSize().height));
    setMinimumSize(new Dimension(0, getPreferredSize().height));
    warning.setVisible(false);
  }

  private String text(String key, Object... args) {
    return prefs.getLocalizedString(VideoPanel.class, "render." + key, args);
  }

  void start(Settings settings, boolean recovery) {
    this.settings = settings;
    phase = recovery ? "checking" : "snapshot";
    job = null;
    elapsed = frameStart = cpuTick = 0;
    first = done = lastDone = 0;
    requested = stopping = false;
    lastFraction = -1;
    lastEstimate = -1;
    tick = System.nanoTime();
    refresh();
    timer.start();
  }

  void attach(RenderJob job) { this.job = job; }
  void begin(Settings settings, int completed) {
    this.settings = settings;
    first = done = completed;
    phase = completed == settings.frames() ? "finishing" : "rendering";
  }
  void encoding() { phase = "encoding"; }
  void completed(int count) {
    done = count;
    phase = count == settings.frames() ? "finishing" : "rendering";
  }
  void stopping() { stopping = true; refresh(); }
  void finish() { timer.stop(); job = null; }

  private static String clock(long millis) {
    if (millis < 0) return "\u2014";
    long seconds = millis / 1000;
    return String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
  }

  private static String percent(double value) {
    return value < 0 ? "\u2014" : String.format("%.0f%%", value);
  }

  static String duration(int frames, int fps) {
    java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance();
    format.setMaximumFractionDigits(3);
    return format.format((double)frames / fps);
  }

  private void refresh() {
    var job = this.job;
    var config = settings;
    int completed = done, total = config.frames();
    String phase = this.phase;
    var sample = job == null || !"rendering".equals(phase) ? null : job.status();
    boolean paused = job != null && job.paused();
    long now = System.nanoTime();
    if (!paused) elapsed += (now - tick) / 1000000;
    tick = now;
    if (lastDone != completed) {
      frameStart = elapsed;
      lastDone = completed;
      lastFraction = -1;
    }
    boolean cycles = CyclesRenderer.class.getName().equals(config.engine());
    if (!cycles && now - cpuTick >= 1000000000L) {
      editor.sample(now);
      cpuTick = now;
    }
    String state = sample == null ? text(phase) : text(sample.phase());
    double fraction = sample != null ? sample.fraction()
        : job != null && "rendering".equals(phase) ? job.frameProgress() : 0;
    if (sample == null && fraction > 0) state = text("coverage", percent(fraction * 100));
    if (sample != null && sample.samples() > 0 && "sampling".equals(sample.phase())) {
      state = (sample.tiles() > 1 ? text("tile", sample.tile(), sample.tiles()) + "   " : "")
          + text("samples", sample.sample(), sample.samples());
    }
    if (stopping) state = text("stopping");
    else if (paused) state = text("paused") + "   " + state;
    else if (requested) state = text("pausing");
    bar.setValue((int)Math.min(9999, (completed + fraction) * 10000 / total));
    String engine = AbstractPhotoRenderer.displayName(config.engine());
    String device = sample != null && sample.device() != null ? " " + sample.device() : "";
    String quality = prefs.getLocalizedString(RenderJob.class, "quality." + config.quality().name());
    title.setText(engine + device + "   \u00b7   " + config.width() + " \u00d7 " + config.height() + "   \u00b7   "
        + quality + "   \u00b7   " + config.fps() + " fps   \u00b7   " + text("duration", duration(total, config.fps())));
    stage.setText(text("frame", Math.min(total, completed + 1), total) + "   \u00b7   " + state);
    long average = completed > first ? frameStart / (completed - first) : -1;
    long active = elapsed - frameStart;
    long remaining = sample != null ? sample.remainingMillis() : -1;
    if (fraction != lastFraction || remaining != lastEstimate) {
      lastFraction = fraction;
      lastEstimate = remaining;
      estimateTime = elapsed;
    }
    if (remaining > 0) remaining -= elapsed - estimateTime;
    if (remaining <= 0 && fraction > 0 && fraction < 1) remaining = Math.round(active * (1 - fraction) / fraction);
    if (remaining < 0 && average > active) remaining = average - active;
    long movie = remaining < 0 || completed >= total ? -1 :
        remaining + (total - completed - 1L) * (average > 0 ? average : active + remaining);
    String frameEta = remaining > 0 ? clock(remaining + 999) : "\\u2014";
    String videoEta = movie > 0 ? clock(movie + 999) : "\\u2014";
    times.setText(text("times", clock(elapsed), frameEta, videoEta));
    for (JLabel label : new JLabel[]{title, stage, times}) label.setToolTipText(label.getText());
    usage.setText((cycles ? text("worker") : "Arwana") + "   CPU "
        + percent(cycles ? sample == null ? -1 : sample.cpu() : editor.cpu())
        + "   GPU " + percent(sample == null ? -1 : sample.gpu())
        + "   \u00b7   " + String.format("%.2f%%", bar.getValue() / 100.0));
    boolean stalled = sample != null && (sample.idle() || sample.quiet()) && !requested && !stopping;
    warning.setVisible(stalled);
    retry.setVisible(stalled);
    if (stalled) warning.setText(text(sample.idle() ? "idle" : "quiet"));
    pause.setEnabled(!stopping && job != null && completed < total);
    pause.setText(text(requested ? "resume" : "pause"));
  }
}
