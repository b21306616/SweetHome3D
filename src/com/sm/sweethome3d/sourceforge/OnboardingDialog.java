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
import com.eteks.sweethome3d.swing.StudioTheme;

/** The same offline tour is available from the editor and the project picker. */
class OnboardingDialog extends JDialog {
  private static final String[] SLIDES = {"PRECISE","EXHAUSTIVE","ACCESSIBLE","ACCURATE"};
  private final UserPreferences preferences;
  private final JButton next = new JButton();
  private final JButton back = new JButton();
  private final JLabel title = StudioTheme.heading("", 23);
  private final JLabel number = StudioTheme.heading("", 14);
  private final JTextArea description = new JTextArea(4,32);
  private final JProgressBar progress = new JProgressBar(0,4);
  private final JPanel art = new JPanel() {
    protected void paintComponent(Graphics g) {
      super.paintComponent(g);
      if (image == null) return;
      double scale = Math.min((getWidth()-24d)/image.getWidth(null),(getHeight()-24d)/image.getHeight(null));
      int width = (int)(image.getWidth(null)*scale);
      int height = (int)(image.getHeight(null)*scale);
      ((Graphics2D)g).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(image, (getWidth()-width)/2, (getHeight()-height)/2, width, height, null);
    }
  };
  private Image image;
  private int slide;

  OnboardingDialog(Window owner, UserPreferences preferences) {
    super(owner, preferences.getLocalizedString(WelcomePane.class, "tour"), ModalityType.APPLICATION_MODAL);
    this.preferences = preferences;
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    setLayout(new BorderLayout());
    art.setBackground(Color.WHITE);
    add(art);
    JPanel body = new JPanel(new BorderLayout(0,10));
    body.setBorder(BorderFactory.createEmptyBorder(16,24,16,24));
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
    description.setFont(UIManager.getFont("Label.font").deriveFont(Font.PLAIN,15f));
    description.setForeground(StudioTheme.MUTED);
    body.add(description);
    JPanel footer = new JPanel(new BorderLayout());
    JButton skip = new JButton(text("skip"));
    skip.addActionListener(e -> dispose());
    footer.add(skip,BorderLayout.LINE_START);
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
    add(progress,BorderLayout.NORTH);
    getRootPane().setDefaultButton(next);
    key("ESCAPE", skip);
    key("LEFT", back);
    key("RIGHT", next);
    display(0);
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    setSize(Math.min(780,screen.width),Math.min(630,screen.height));
    setMinimumSize(new Dimension(Math.min(540,screen.width),Math.min(420,screen.height)));
    setLocationRelativeTo(owner != null && owner.getWidth() > 0 ? owner : null);
  }

  private void key(String key,JButton button) {
    getRootPane().registerKeyboardAction(e -> button.doClick(),KeyStroke.getKeyStroke(key),JComponent.WHEN_IN_FOCUSED_WINDOW);
  }

  private String text(String key) {
    return preferences.getLocalizedString(WelcomePane.class,key);
  }

  private void display(int index) {
    if (index >= SLIDES.length) {
      dispose();
      return;
    }
    slide = index;
    String key = SLIDES[index];
    title.setText(preferences.getLocalizedString(OnboardingDialog.class,key + "_title"));
    description.setText(preferences.getLocalizedString(OnboardingDialog.class,key + "_description"));
    next.requestFocusInWindow();
    number.setText((index + 1) + " / " + SLIDES.length);
    progress.setValue(index+1);
    back.setEnabled(index>0);
    next.setText(text(index==SLIDES.length-1 ? "start" : "next"));
    image = new ImageIcon(getClass().getResource("resources/onboarding/" + (index+1) + ".png")).getImage();
    art.repaint();
  }
}
