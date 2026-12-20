/*
 * OnboardingDialog.java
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA 02111-1307 USA
 */
package com.sm.sweethome3d.sourceforge;


import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import com.eteks.sweethome3d.WelcomePane;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.swing.HomePane;
import com.eteks.sweethome3d.swing.StudioTheme;
import com.eteks.sweethome3d.viewcontroller.HomeView.ActionType;

/** The same offline tour is available from the editor and the project picker. */
class OnboardingDialog extends JDialog {
  private static final TutorialLesson[] LESSONS = TutorialLesson.values();
  private final UserPreferences preferences;
  private final HomePane[] editors = new HomePane[LESSONS.length];
  private final JPanel practice = new JPanel(new BorderLayout());
  private final JButton next = new JButton();
  private final JButton back = new JButton();
  private final JLabel title = StudioTheme.heading("", 20);
  private final JLabel number = StudioTheme.heading("", 14);
  private final JTextArea description = new JTextArea(2,32);
  private final JProgressBar progress = new JProgressBar(0,LESSONS.length);
  private int slide;

  OnboardingDialog(Window owner, UserPreferences preferences) {
    super(owner, preferences.getLocalizedString(WelcomePane.class, "tour"), ModalityType.APPLICATION_MODAL);
    this.preferences = preferences;
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    setLayout(new BorderLayout());
    add(practice);
    JPanel body = new JPanel(new BorderLayout(0,6));
    body.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createMatteBorder(1,0,0,0,StudioTheme.LINE),
        BorderFactory.createEmptyBorder(10,20,12,20)));
    JPanel heading = new JPanel(new BorderLayout());
    heading.add(title);
    number.setForeground(StudioTheme.TEAL);
    heading.add(number,BorderLayout.LINE_END);
    body.add(heading,BorderLayout.NORTH);
    description.setWrapStyleWord(true);
    description.setLineWrap(true);
    description.setEditable(false);
    description.setFocusable(false);
    description.setOpaque(false);
    description.setFont(StudioTheme.type("Segoe UI",14));
    description.setForeground(StudioTheme.MUTED);
    JScrollPane copy = new JScrollPane(description,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
        JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    copy.setBorder(BorderFactory.createEmptyBorder());
    body.add(copy);
    JPanel footer = new JPanel(new BorderLayout());
    JButton skip = new JButton(text("skip"));
    skip.addActionListener(e -> dispose());
    JButton reset = new JButton(lessonText("reset"));
    reset.addActionListener(e -> {
      editors[slide] = null;
      display(slide);
    });
    JPanel secondary = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
    secondary.add(skip);
    secondary.add(reset);
    footer.add(secondary,BorderLayout.LINE_START);
    JLabel note = new JLabel(lessonText("temporary")) {
      @Override protected void paintComponent(Graphics g) {
        if (getWidth() >= getPreferredSize().width) super.paintComponent(g);
      }
    };
    note.setBorder(BorderFactory.createEmptyBorder(0,6,0,6));
    note.setForeground(StudioTheme.MUTED);
    note.setFont(StudioTheme.secondaryFont());
    reset.setToolTipText(note.getText());
    footer.add(note,BorderLayout.CENTER);
    JPanel actions = new JPanel(new GridLayout(1,2,8,0));
    back.setText(text("back"));
    back.addActionListener(e -> display(slide-1));
    next.addActionListener(e -> display(slide+1));
    StudioTheme.primary(next);
    actions.add(back);
    actions.add(next);
    footer.add(actions,BorderLayout.LINE_END);
    body.add(footer,BorderLayout.SOUTH);
    add(body,BorderLayout.SOUTH);
    progress.setPreferredSize(new Dimension(80,5));
    add(progress,BorderLayout.NORTH);
    // Keep Enter available for exact wall lengths and editing fields in the embedded editor.
    key("ENTER", next);
    key("ESCAPE", skip);
    key("LEFT", back);
    key("RIGHT", next);
    addWindowListener(new WindowAdapter() {
      @Override public void windowOpened(WindowEvent event) {
        next.requestFocusInWindow();
      }
    });
    display(0);
    Rectangle screen = StudioTheme.workArea(owner);
    setSize(Math.min(1090,screen.width),Math.min(810,screen.height));
    setMinimumSize(new Dimension(Math.min(720,screen.width),Math.min(540,screen.height)));
    setLocationRelativeTo(owner != null && owner.getWidth() > 0 ? owner : null);
  }

  private void key(String key,JButton button) {
    getRootPane().registerKeyboardAction(e -> {
      Component focus = getFocusOwner();
      if ("ENTER".equals(key) && focus instanceof AbstractButton focused) focused.doClick();
      else if (focus == null || !SwingUtilities.isDescendingFrom(focus, practice)) button.doClick();
    },KeyStroke.getKeyStroke(key),JComponent.WHEN_IN_FOCUSED_WINDOW);
  }

  private String text(String key) {
    return preferences.getLocalizedString(WelcomePane.class,key);
  }

  private String lessonText(String key) {
    return preferences.getLocalizedString(OnboardingDialog.class, key);
  }

  private void display(int index) {
    if (index >= LESSONS.length) {
      dispose();
      return;
    }
    // Photo and video tools are modeless children. Close them before unmounting their 3D view.
    for (Window child : getOwnedWindows()) {
      if (child instanceof JDialog && child.isDisplayable()) child.dispose();
    }
    practice.removeAll();
    slide = index;
    TutorialLesson lesson = LESSONS[index];
    if (editors[index] == null) editors[index] = lesson.createEditor(preferences);
    HomePane editor = editors[index];
    practice.add(editor);
    practice.revalidate();
    practice.repaint();
    title.setText(lessonText(lesson.name() + "_title"));
    boolean unavailable = lesson.usesCamera() && editor.getActionMap().get(ActionType.VIEW_FROM_TOP) == null;
    description.setText(lessonText(unavailable ? "no3D" : lesson.name() + "_description"));
    description.setCaretPosition(0);
    next.requestFocusInWindow();
    number.setText((index + 1) + " / " + LESSONS.length);
    progress.setValue(index+1);
    back.setEnabled(index>0);
    next.setText(text(index==LESSONS.length-1 ? "start" : "next"));
  }
}
