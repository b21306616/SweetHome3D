package com.eteks.sweethome3d.swing;

import java.awt.*;
import javax.swing.*;

/** Retain the original buttons, toggle models and plugin callbacks in the overflow menu. */
final class StudioToolBar extends UnfocusableToolBar {
  private final JButton more = new JButton(StudioImages.action("more.png"));

  void translate(com.eteks.sweethome3d.model.UserPreferences prefs) {
    String label = prefs.getLocalizedString(com.eteks.sweethome3d.WelcomePane.class,"more");
    more.getAccessibleContext().setAccessibleName(label);
    more.setToolTipText(label);
  }

  void finish(com.eteks.sweethome3d.model.UserPreferences prefs) {
    setFloatable(false);
    translate(prefs);
    setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1,0,1,0,StudioTheme.LINE),
        BorderFactory.createEmptyBorder(6,8,6,8)));
    for (Component child : getComponents()) {
      if (child instanceof AbstractButton button) {
        button.setMargin(new Insets(5,5,5,5));
        button.getAccessibleContext().setAccessibleName(button.getToolTipText());
        button.addPropertyChangeListener("ToolTipText", event ->
            button.getAccessibleContext().setAccessibleName((String)event.getNewValue()));
      }
    }
    more.addActionListener(e -> {
      JPopupMenu menu = new JPopupMenu();
      for (Component child : getComponents()) {
        if (child instanceof AbstractButton button && child != more && child.getWidth() == 0) {
          Action original = (Action)button.getClientProperty("studio.action");
          String title = original != null ? (String)original.getValue(Action.NAME) : null;
          if (title == null) title = button.getToolTipText();
          JMenuItem item = button instanceof JToggleButton
              ? new JCheckBoxMenuItem(title,button.getIcon(),button.isSelected())
              : new JMenuItem(title,button.getIcon());
          item.setEnabled(button.isEnabled());
          item.addActionListener(click -> button.doClick(0));
          menu.add(item);
        }
      }
      menu.show(more, more.getWidth()-menu.getPreferredSize().width, more.getHeight());
    });
    add(more);
  }

  @Override public Dimension getMinimumSize() { return new Dimension(48,48); }

  @Override public Dimension getPreferredSize() {
    return new Dimension(600,Math.max(48,super.getPreferredSize().height));
  }

  @Override public void doLayout() {
    Insets edge = getInsets();
    int width = getWidth()-edge.left-edge.right;
    int required = 0;
    for (Component child : getComponents()) {
      if (child != more) required += child.getPreferredSize().width + 3;
    }
    int reserve = required > width ? more.getPreferredSize().width+4 : 0;
    int x = 0;
    boolean overflow = false;
    boolean ltr = getComponentOrientation().isLeftToRight();
    for (Component child : getComponents()) {
      int w = child.getPreferredSize().width;
      if (child == more) {
        if (reserve == 0) w = 0;
        x = width-w;
      } else {
        overflow |= x+w > width-reserve;
        if (overflow) w = 0;
      }
      child.setBounds(edge.left + (ltr ? x : width-x-w),edge.top,w,getHeight()-edge.top-edge.bottom);
      x += w+3;
    }
  }
}
