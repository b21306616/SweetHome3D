/*
 * PhotoSizeAndQualityPanel.java 25 nov 2012
 *
 * Sweet Home 3D, Copyright (c) 2026 Space Mushrooms <info@sweethome3d.com>
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */
package com.eteks.sweethome3d.swing;

import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.lang.ref.WeakReference;
import java.util.Locale;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.AncestorEvent;
import javax.swing.event.AncestorListener;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import com.eteks.sweethome3d.model.AspectRatio;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.tools.OperatingSystem;
import com.eteks.sweethome3d.viewcontroller.AbstractPhotoController;

/**
 * A panel to edit photo size and quality.
 * @author Emmanuel Puybaret
 */
public class PhotoSizeAndQualityPanel extends JPanel {
  private JLabel                        widthLabel;
  private JSpinner                      widthSpinner;
  private JLabel                        heightLabel;
  private JSpinner                      heightSpinner;
  private JCheckBox                     applyProportionsCheckBox;
  private JComboBox<AspectRatio> aspectRatioComboBox;
  private JLabel                qualityLabel;
  private ExportQualityComboBox qualityComboBox;
  private javax.swing.JButton           autoSize;
  private int                           recommendedWidth;

  public PhotoSizeAndQualityPanel(Home home,
                    UserPreferences preferences,
                    AbstractPhotoController controller) {
    super(new GridBagLayout());
    createComponents(home, preferences, controller);
    setMnemonics(preferences);
    layoutComponents();

    preferences.addPropertyChangeListener(UserPreferences.Property.LANGUAGE, new LanguageChangeListener(this));
  }

  /**
   * Creates and initializes components.
   */
  private void createComponents(final Home home,
                                final UserPreferences preferences,
                                final AbstractPhotoController controller) {
    // Create width label and spinner bound to WIDTH controller property
    this.widthLabel = new JLabel();
    final SpinnerNumberModel widthSpinnerModel = new SpinnerNumberModel(480, 10, 10000, 10);
    this.widthSpinner = new AutoCommitSpinner(widthSpinnerModel);
    widthSpinnerModel.setValue(controller.getWidth());
    widthSpinnerModel.addChangeListener(new ChangeListener() {
        public void stateChanged(ChangeEvent ev) {
          controller.setWidth(((Number)widthSpinnerModel.getValue()).intValue());
        }
      });
    controller.addPropertyChangeListener(AbstractPhotoController.Property.WIDTH,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            widthSpinnerModel.setValue(controller.getWidth());
          }
        });


    // Create height label and spinner bound to HEIGHT controller property
    this.heightLabel = new JLabel();
    final SpinnerNumberModel heightSpinnerModel = new SpinnerNumberModel(480, 10, 10000, 10);
    this.heightSpinner = new AutoCommitSpinner(heightSpinnerModel);
    heightSpinnerModel.setValue(controller.getHeight());
    heightSpinnerModel.addChangeListener(new ChangeListener() {
        public void stateChanged(ChangeEvent ev) {
          controller.setHeight(((Number)heightSpinnerModel.getValue()).intValue());
        }
      });
    controller.addPropertyChangeListener(AbstractPhotoController.Property.HEIGHT,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            heightSpinnerModel.setValue(controller.getHeight());
          }
        });

    // Create apply proportions check box bound to ASPECT_RATIO controller property
    boolean notFreeAspectRatio = controller.getAspectRatio() != AspectRatio.FREE_RATIO;
    this.applyProportionsCheckBox = new JCheckBox();
    this.applyProportionsCheckBox.setSelected(notFreeAspectRatio);
    this.applyProportionsCheckBox.addItemListener(new ItemListener() {
        public void itemStateChanged(ItemEvent ev) {
          controller.setAspectRatio(applyProportionsCheckBox.isSelected()
              ? (AspectRatio)aspectRatioComboBox.getSelectedItem()
              : AspectRatio.FREE_RATIO);
        }
      });
    this.aspectRatioComboBox = new JComboBox<>(new AspectRatio [] {
        AspectRatio.VIEW_3D_RATIO,
        AspectRatio.SQUARE_RATIO,
        AspectRatio.RATIO_4_3,
        AspectRatio.RATIO_3_2,
        AspectRatio.RATIO_16_9,
        AspectRatio.RATIO_2_1,
        AspectRatio.RATIO_24_10});
    this.aspectRatioComboBox.setRenderer(new DefaultListCellRenderer() {
        @Override
        public Component getListCellRendererComponent(JList list, Object value,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
          AspectRatio aspectRatio = (AspectRatio)value;
          String displayedValue = "";
          if (aspectRatio != AspectRatio.FREE_RATIO) {
            switch (aspectRatio) {
              case VIEW_3D_RATIO :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.view3DRatio.text");
                break;
              case SQUARE_RATIO :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.squareRatio.text");
                break;
              case RATIO_4_3 :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.4_3Ratio.text");
                break;
              case RATIO_3_2 :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.3_2Ratio.text");
                break;
              case RATIO_16_9 :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.16_9Ratio.text");
                break;
              case RATIO_2_1 :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.2_1Ratio.text");
                break;
              case RATIO_24_10 :
                displayedValue = preferences.getLocalizedString(
                    PhotoSizeAndQualityPanel.class, "aspectRatioComboBox.2.40_1Ratio.text");
                break;
            }
          }
          return super.getListCellRendererComponent(list, displayedValue, index, isSelected,
              cellHasFocus);
        }
      });
    this.aspectRatioComboBox.addItemListener(new ItemListener() {
        public void itemStateChanged(ItemEvent ev) {
          controller.setAspectRatio((AspectRatio)aspectRatioComboBox.getSelectedItem());
        }
      });
    this.aspectRatioComboBox.setEnabled(notFreeAspectRatio);
    this.aspectRatioComboBox.setSelectedItem(controller.getAspectRatio());
    controller.addPropertyChangeListener(AbstractPhotoController.Property.ASPECT_RATIO,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            boolean notFreeAspectRatio = controller.getAspectRatio() != AspectRatio.FREE_RATIO;
            applyProportionsCheckBox.setSelected(notFreeAspectRatio);
            aspectRatioComboBox.setEnabled(notFreeAspectRatio);
            aspectRatioComboBox.setSelectedItem(controller.getAspectRatio());
          }
        });

    this.qualityLabel = new JLabel();
    this.qualityComboBox = new ExportQualityComboBox(preferences, controller::getQuality, controller::setQuality);
    this.qualityLabel.setLabelFor(this.qualityComboBox);
    controller.addPropertyChangeListener(AbstractPhotoController.Property.QUALITY, event -> {
      qualityComboBox.refresh();
      recommendedWidth = com.eteks.sweethome3d.viewcontroller.RenderSize.width(home, false, preferences);
      autoSize.setText(preferences.getLocalizedString(RenderJob.class, "auto.text", recommendedWidth));
    });
    this.recommendedWidth = com.eteks.sweethome3d.viewcontroller.RenderSize.width(home, false, preferences);
    this.autoSize = new javax.swing.JButton();
    this.autoSize.addActionListener(ev -> {
      int oldWidth = controller.getWidth();
      int oldHeight = controller.getHeight();
      controller.setWidth(recommendedWidth);
      if (controller.getAspectRatio() == AspectRatio.FREE_RATIO) {
        controller.setHeight(Math.round((float)recommendedWidth * oldHeight / Math.max(1, oldWidth)));
      }
    });

    // Listener on 3D view notified when its size changes
    final JComponent view3D = (JComponent)controller.get3DView();
    final ComponentAdapter view3DSizeListener = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent ev) {
          controller.set3DViewAspectRatio((float)view3D.getWidth() / view3D.getHeight());
        }
      };
    addAncestorListener(new AncestorListener() {
        public void ancestorAdded(AncestorEvent ev) {
          view3D.addComponentListener(view3DSizeListener);
        }

        public void ancestorRemoved(AncestorEvent ev) {
          view3D.removeComponentListener(view3DSizeListener);
        }

        public void ancestorMoved(AncestorEvent ev) {
        }
      });

    setComponentTexts(preferences);
  }
  /**
   * Sets the texts of the components.
   */
  private void setComponentTexts(UserPreferences preferences) {
    this.widthLabel.setText(SwingTools.getLocalizedLabelText(preferences,
        PhotoSizeAndQualityPanel.class, "widthLabel.text"));
    this.heightLabel.setText(SwingTools.getLocalizedLabelText(preferences,
        PhotoSizeAndQualityPanel.class, "heightLabel.text"));
    this.applyProportionsCheckBox.setText(SwingTools.getLocalizedLabelText(preferences,
        PhotoSizeAndQualityPanel.class, "applyProportionsCheckBox.text"));
    this.qualityLabel.setText(SwingTools.getLocalizedLabelText(preferences,
        PhotoSizeAndQualityPanel.class, "qualityLabel.text"));
    this.autoSize.setText(preferences.getLocalizedString(RenderJob.class, "auto.text", recommendedWidth));
  }

  /**
   * Sets components mnemonics and label / component associations.
   */
  private void setMnemonics(UserPreferences preferences) {
    if (!OperatingSystem.isMacOSX()) {
      this.widthLabel.setDisplayedMnemonic(KeyStroke.getKeyStroke(preferences.getLocalizedString(
          PhotoSizeAndQualityPanel.class, "widthLabel.mnemonic")).getKeyCode());
      this.widthLabel.setLabelFor(this.widthSpinner);
      this.heightLabel.setDisplayedMnemonic(KeyStroke.getKeyStroke(preferences.getLocalizedString(
          PhotoSizeAndQualityPanel.class, "heightLabel.mnemonic")).getKeyCode());
      this.heightLabel.setLabelFor(this.heightSpinner);
      this.applyProportionsCheckBox.setMnemonic(KeyStroke.getKeyStroke(preferences.getLocalizedString(
          PhotoSizeAndQualityPanel.class, "applyProportionsCheckBox.mnemonic")).getKeyCode());
      this.qualityLabel.setDisplayedMnemonic(KeyStroke.getKeyStroke(preferences.getLocalizedString(
          PhotoSizeAndQualityPanel.class, "qualityLabel.mnemonic")).getKeyCode());
    }
  }

  /**
   * Preferences property listener bound to this panel with a weak reference to avoid
   * strong link between user preferences and this panel.
   */
  public static class LanguageChangeListener implements PropertyChangeListener {
    private final WeakReference<PhotoSizeAndQualityPanel> photoPanel;

    public LanguageChangeListener(PhotoSizeAndQualityPanel photoPanel) {
      this.photoPanel = new WeakReference<PhotoSizeAndQualityPanel>(photoPanel);
    }

    public void propertyChange(PropertyChangeEvent ev) {
      // If photo panel was garbage collected, remove this listener from preferences
      PhotoSizeAndQualityPanel photoPanel = this.photoPanel.get();
      UserPreferences preferences = (UserPreferences)ev.getSource();
      if (photoPanel == null) {
        preferences.removePropertyChangeListener(UserPreferences.Property.LANGUAGE, this);
      } else {
        photoPanel.applyComponentOrientation(ComponentOrientation.getOrientation(Locale.getDefault()));
        photoPanel.setComponentTexts(preferences);
        photoPanel.setMnemonics(preferences);
      }
    }
  }

  /**
   * Layouts panel components in panel with their labels.
   */
  private void layoutComponents() {
    int labelAlignment = OperatingSystem.isMacOSX()
        ? JLabel.TRAILING
        : JLabel.LEADING;
    int standardGap = Math.round(5 * SwingTools.getResolutionScale());
    // First row
    Insets labelInsets = new Insets(0, 0, 0, standardGap);
    add(this.widthLabel, new GridBagConstraints(
        0, 0, 1, 1, 0, 0, GridBagConstraints.CENTER,
        GridBagConstraints.HORIZONTAL, labelInsets, 0, 0));
    // Use HORIZONTAL fill constraint with label alignment to ensure
    // label is correctly sized in small dialogs
    this.widthLabel.setHorizontalAlignment(labelAlignment);
    Insets componentInsets = new Insets(0, 0, 0, 10);
    add(this.widthSpinner, new GridBagConstraints(
        1, 0, 1, 1, 0, 0, GridBagConstraints.LINE_START,
        GridBagConstraints.HORIZONTAL, componentInsets, 0, 0));
    add(this.heightLabel, new GridBagConstraints(
        2, 0, 1, 1, 0, 0, GridBagConstraints.CENTER,
        GridBagConstraints.HORIZONTAL, labelInsets, 0, 0));
    this.heightLabel.setHorizontalAlignment(labelAlignment);
    add(this.heightSpinner, new GridBagConstraints(
        3, 0, 1, 1, 0, 0, GridBagConstraints.LINE_START,
        GridBagConstraints.HORIZONTAL, new Insets(0, 0, 0, 0), 0, 0));
    // Second row
    JPanel proportionsPanel = new JPanel();
    proportionsPanel.add(this.applyProportionsCheckBox);
    proportionsPanel.add(this.aspectRatioComboBox);
    proportionsPanel.add(this.autoSize);
    add(proportionsPanel, new GridBagConstraints(
        0, 1, 4, 1, 0, 0, GridBagConstraints.CENTER,
        GridBagConstraints.HORIZONTAL, new Insets(0, 0, 0, 0), 0, 0));
    // Third row
    add(this.qualityLabel, new GridBagConstraints(
        0, 3, 1, 1, 0, 0, GridBagConstraints.CENTER,
        GridBagConstraints.HORIZONTAL, new Insets(0, 0, 0, standardGap), 0, 0));
    this.qualityLabel.setHorizontalAlignment(labelAlignment);
    add(this.qualityComboBox, new GridBagConstraints(
        1, 3, 3, 1, 0, 0, GridBagConstraints.LINE_START,
        GridBagConstraints.HORIZONTAL, new Insets(0, 0, 0, 0), 0, 0));
  }

  /**
   * Enables or disables this panel and its components.
   */
  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    this.widthSpinner.setEnabled(enabled);
    this.heightSpinner.setEnabled(enabled);
    this.applyProportionsCheckBox.setEnabled(enabled);
    this.aspectRatioComboBox.setEnabled(enabled && this.applyProportionsCheckBox.isSelected());
    this.autoSize.setEnabled(enabled);
    this.qualityComboBox.setEnabled(enabled);
  }

  /**
   * Enables or disables components that allow to force proportions.
   */
  public void setProportionsChoiceEnabled(boolean enabled) {
    this.applyProportionsCheckBox.setEnabled(enabled);
    this.aspectRatioComboBox.setEnabled(enabled && this.applyProportionsCheckBox.isSelected());
  }
}
