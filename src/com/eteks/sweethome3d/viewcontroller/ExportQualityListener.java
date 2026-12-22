package com.eteks.sweethome3d.viewcontroller;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.lang.ref.WeakReference;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.model.UserPreferences.ExportQuality;

/** Keep open dialogs in sync without retaining closed homes in the user profile. */
final class ExportQualityListener implements PropertyChangeListener {
  private final WeakReference<PropertyChangeSupport> target;
  private final UserPreferences.Property property;

  private ExportQualityListener(UserPreferences.Property property, PropertyChangeSupport target) {
    this.target = new WeakReference<>(target);
    this.property = property;
  }

  static void bind(UserPreferences preferences, UserPreferences.Property property, PropertyChangeSupport target) {
    preferences.addPropertyChangeListener(property, new ExportQualityListener(property, target));
  }

  public void propertyChange(PropertyChangeEvent event) {
    PropertyChangeSupport changes = target.get();
    if (changes == null) {
      ((UserPreferences)event.getSource()).removePropertyChangeListener(property, this);
    } else {
      changes.firePropertyChange("QUALITY", ((ExportQuality)event.getOldValue()).ordinal(),
          ((ExportQuality)event.getNewValue()).ordinal());
    }
  }
}
