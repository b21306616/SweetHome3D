package com.eteks.sweethome3d.swing;

import java.awt.Component;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import javax.swing.*;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.model.UserPreferences.ExportQuality;

/** The same choices and labels for photos, viewpoints and video. */
final class ExportQualityComboBox extends JComboBox<ExportQuality> {
  private final IntSupplier selection;

  ExportQualityComboBox(UserPreferences preferences, IntSupplier selection, IntConsumer onSelect) {
    super(ExportQuality.values());
    setRenderer(new DefaultListCellRenderer() {
      @Override
      public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                    boolean selected, boolean focus) {
        String text = value == null ? "" : preferences.getLocalizedString(RenderJob.class, "quality." + value);
        return super.getListCellRendererComponent(list, text, index, selected, focus);
      }
    });
    this.selection = selection;
    refresh();
    addActionListener(e -> {
      if (isEnabled() && getSelectedIndex() != selection.getAsInt()) onSelect.accept(getSelectedIndex());
    });
  }

  void refresh() {
    if (isEnabled() && selection != null) setSelectedIndex(selection.getAsInt());
  }

  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    // Keep the running job's profile visible until it finishes.
    if (enabled) refresh();
  }
}
