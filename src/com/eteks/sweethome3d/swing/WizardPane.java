/*
 * WizardPane.java 7 juin 07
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

import java.awt.BorderLayout;
import com.eteks.sweethome3d.viewcontroller.ImportedFurnitureWizardController;
import com.eteks.sweethome3d.viewcontroller.ImportedTextureWizardController;
import com.eteks.sweethome3d.viewcontroller.BackgroundImageWizardController;
import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.util.Locale;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.tools.OperatingSystem;
import com.eteks.sweethome3d.viewcontroller.DialogView;
import com.eteks.sweethome3d.viewcontroller.View;
import com.eteks.sweethome3d.viewcontroller.WizardController;

/**
 * Wizard pane.
 * @author Emmanuel Puybaret
 */
public class WizardPane extends JOptionPane implements DialogView {
  private final UserPreferences  preferences;
  private final WizardController controller;
  private JButton          backOptionButton;
  private JButton          nextFinishOptionButton;
  private String           defaultTitle;
  private JDialog          dialog;

  /**
   * Creates a wizard view controlled by <code>controller</code>.
   */
  public WizardPane(UserPreferences preferences,
                    final WizardController controller) {
    this.preferences = preferences;
    this.controller = controller;
    this.defaultTitle = preferences.getLocalizedString(WizardPane.class, "wizard.title");

    setMessage(new JPanel(new BorderLayout(10, 0)));

    createOptionButtons(preferences, controller);
    setOptionType(DEFAULT_OPTION);
    String cancelOption = preferences.getLocalizedString(WizardPane.class, "cancelOption");
    // Make backOptionButton appear at left of nextFinishOptionButton
    if (UIManager.getBoolean("OptionPane.isYesLast")
        || OperatingSystem.isMacOSX()) {
      setOptions(new Object [] {this.nextFinishOptionButton, this.backOptionButton, cancelOption});
    } else {
      setOptions(new Object [] {this.backOptionButton, this.nextFinishOptionButton, cancelOption});
    }
    setInitialValue(this.nextFinishOptionButton);

    // Measure the fixed progress row before sizing the scrollable step.
    showProgress(controller);
    updateStepView(controller);
    controller.addPropertyChangeListener(WizardController.Property.STEP_VIEW,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            updateStepView(controller);
          }
        });

    StudioTheme.primary(this.nextFinishOptionButton);
  }

  private void createOptionButtons(UserPreferences preferences,
                                   final WizardController controller) {
    this.backOptionButton = new JButton(SwingTools.getLocalizedLabelText(preferences,
        WizardPane.class, "backOptionButton.text"));
    this.backOptionButton.setFont(UIManager.getFont("OptionPane.buttonFont"));
    this.backOptionButton.setEnabled(controller.isBackStepEnabled());
    controller.addPropertyChangeListener(WizardController.Property.BACK_STEP_ENABLED,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            backOptionButton.setEnabled(controller.isBackStepEnabled());
          }
        });
    if (!OperatingSystem.isMacOSX()) {
      this.backOptionButton.setMnemonic(
          KeyStroke.getKeyStroke(preferences.getLocalizedString(
              WizardPane.class, "backOptionButton.mnemonic")).getKeyCode());
    }

    this.nextFinishOptionButton = new JButton();
    this.nextFinishOptionButton.setFont(UIManager.getFont("Button.font"));
    this.nextFinishOptionButton.setEnabled(controller.isNextStepEnabled());
    controller.addPropertyChangeListener(WizardController.Property.NEXT_STEP_ENABLED,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            nextFinishOptionButton.setEnabled(controller.isNextStepEnabled());
          }
        });

    // Update nextFinishButton text and mnemonic
    updateNextFinishOptionButton(controller);
    controller.addPropertyChangeListener(WizardController.Property.LAST_STEP,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            updateNextFinishOptionButton(controller);
          }
        });

    // Add action listeners
    this.backOptionButton.addActionListener(new ActionListener() {
        public void actionPerformed(ActionEvent ev) {
          controller.goBackToPreviousStep();
        }
      });

    this.nextFinishOptionButton.addActionListener(new ActionListener() {
        public void actionPerformed(ActionEvent ev) {
          if (controller.isLastStep()) {
            controller.finish();
            setValue(nextFinishOptionButton);
            if (dialog != null) {
              dialog.setVisible(false);
            }
          } else {
            controller.goToNextStep();
          }
        }
      });
  }

  /**
   * Sets whether this wizard view is displaying the last step or not.
   */
  private void updateNextFinishOptionButton(WizardController controller) {
    this.nextFinishOptionButton.setText(SwingTools.getLocalizedLabelText(this.preferences, WizardPane.class,
        controller.isLastStep()
            ? "finishOptionButton.text"
            : "nextOptionButton.text"));
    if (!OperatingSystem.isMacOSX()) {
      this.nextFinishOptionButton.setMnemonic(KeyStroke.getKeyStroke(
          this.preferences.getLocalizedString(WizardPane.class,
              controller.isLastStep()
                  ? "finishOptionButton.mnemonic"
                  : "nextOptionButton.mnemonic")).getKeyCode());
    }
  }

  /**
   * Updates the step view displayed by this wizard view.
   */
  private void updateStepView(WizardController controller) {
    JPanel messagePanel = (JPanel)getMessage();
    // Clean previous step view
    Component previousStepView = ((BorderLayout)messagePanel.getLayout()).getLayoutComponent(BorderLayout.CENTER);
    if (previousStepView != null) {
      messagePanel.remove(previousStepView);
    }
    // Add new step view
    View stepView = controller.getStepView();
    if (stepView  != null) {
      Component header = ((BorderLayout)messagePanel.getLayout()).getLayoutComponent(BorderLayout.NORTH);
      int height = header.isVisible() ? header.getPreferredSize().height : 0;
      messagePanel.add(StudioTheme.fit((JComponent)stepView,this.dialog,height), BorderLayout.CENTER);
    }
    if (this.dialog != null && !this.controller.isResizable()) {
      this.dialog.pack();
    }
  }

  /**
   * Display actual navigation progress, including when moving backwards.
   */
  private void showProgress(WizardController controller) {
    JPanel message = (JPanel)getMessage();
    javax.swing.JProgressBar progress = new javax.swing.JProgressBar();
    progress.setPreferredSize(new java.awt.Dimension(80,5));
    JLabel caption = StudioTheme.heading("",19);
    JPanel header = new JPanel(new BorderLayout(12,0));
    header.setBorder(javax.swing.BorderFactory.createEmptyBorder(0,0,14,0));
    header.add(caption, BorderLayout.LINE_START);
    JPanel track = new JPanel(new java.awt.GridBagLayout());
    track.add(progress, new java.awt.GridBagConstraints(0,0,1,1,1,0,
        java.awt.GridBagConstraints.CENTER,java.awt.GridBagConstraints.HORIZONTAL,new Insets(0,0,0,0),0,0));
    header.add(track);
    message.add(header,BorderLayout.NORTH);
    java.util.function.Consumer<Enum<?>> update = step -> {
      if (step != null) {
        int total = step.getDeclaringClass().getEnumConstants().length;
        progress.setMaximum(total);
        progress.setValue(step.ordinal()+1);
        caption.setText(progress.getValue() + " / " + total);
      }
    };
    if (controller instanceof ImportedFurnitureWizardController steps) {
      steps.addPropertyChangeListener(ImportedFurnitureWizardController.Property.STEP,e -> update.accept(steps.getStep()));
      update.accept(steps.getStep());
    } else if (controller instanceof ImportedTextureWizardController steps) {
      steps.addPropertyChangeListener(ImportedTextureWizardController.Property.STEP,e -> update.accept(steps.getStep()));
      update.accept(steps.getStep());
    } else if (controller instanceof BackgroundImageWizardController steps) {
      steps.addPropertyChangeListener(BackgroundImageWizardController.Property.STEP,e -> update.accept(steps.getStep()));
      update.accept(steps.getStep());
    } else {
      header.setVisible(false);
    }
  }

  /**
   * Displays this wizard view in a modal dialog.
   */
  public void displayView(View parentView) {
    this.dialog = createDialog(SwingUtilities.getRootPane((JComponent)parentView),
        this.controller.getTitle() != null
            ? this.controller.getTitle()
            : this.defaultTitle);
    this.controller.addPropertyChangeListener(WizardController.Property.TITLE,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            dialog.setTitle(controller.getTitle() != null
                                ? controller.getTitle()
                                : defaultTitle);
          }
        });

    this.dialog.applyComponentOrientation(ComponentOrientation.getOrientation(Locale.getDefault()));
    this.dialog.setResizable(this.controller.isResizable());
    this.controller.addPropertyChangeListener(WizardController.Property.RESIZABLE,
        new PropertyChangeListener() {
          public void propertyChange(PropertyChangeEvent ev) {
            dialog.setResizable(controller.isResizable());
          }
        });

    if (OperatingSystem.isMacOSXLionOrSuperior()
        && OperatingSystem.isJavaVersionGreaterOrEqual("1.7")) {
      // Add a listener that brings dialog to front when it is shown
      this.dialog.addComponentListener(new ComponentAdapter() {
          @Override
          public void componentShown(ComponentEvent ev) {
            dialog.toFront();
            dialog.removeComponentListener(this);
          }
        });
    }

    // The owner's monitor may differ from the default screen used at construction.
    updateStepView(this.controller);
    this.dialog.pack();
    this.dialog.setLocationRelativeTo((Component)parentView);
    StudioTheme.constrainToWorkArea(this.dialog,(Component)parentView);
    this.dialog.setMinimumSize(this.dialog.getSize());
    this.dialog.setVisible(true);
    this.dialog.dispose();
  }
}
