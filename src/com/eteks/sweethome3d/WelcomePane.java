package com.eteks.sweethome3d;

import java.awt.*;
import java.awt.event.*;
import java.io.File;
import javax.swing.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.HomePane;
import com.eteks.sweethome3d.swing.IconManager;
import com.eteks.sweethome3d.swing.StudioTheme;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.*;
import com.sm.sweethome3d.sourceforge.SourceForgeSupport;

/** Project picker. The application creates a document window only after a successful choice. */
public final class WelcomePane extends JPanel implements com.eteks.sweethome3d.viewcontroller.View {
  private final SweetHome3D app;
  private final UserPreferences prefs;
  private final JFrame frame;
  private final JPanel recent = new JPanel(new GridLayout(0, 1, 0, 4));
  private final JLabel empty;
  private final Image art = new ImageIcon(WelcomePane.class.getResource("resources/splashScreen@2x.jpg")).getImage();
  private HomeController opener;

  WelcomePane(SweetHome3D app) {
    super(new BorderLayout());
    this.app = app;
    this.prefs = app.getUserPreferences();
    this.frame = new JFrame(text("welcome") + " - " + app.getName());
    frame.setName("welcome");
    frame.setIconImage(new ImageIcon(getClass().getResource("resources/frameIcon32x32.png")).getImage());
    frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
    frame.addWindowListener(new WindowAdapter() {
      public void windowClosing(WindowEvent e) {
        close();
        app.exitWelcome();
      }
    });
    frame.setContentPane(this);
    JPanel hero = new JPanel(new GridBagLayout()) {
      protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int width = Math.min(getWidth()/2, getHeight()*2);
        int left = getWidth() - width;
        Graphics2D copy = (Graphics2D)g.create();
        copy.clipRect(left, 0, width, getHeight());
        copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int crop = Math.max(0,300-385*getHeight()/Math.max(1,width));
        copy.drawImage(art, left, 0, getWidth(), getHeight(), 430, crop, 1200, 600-crop, null);
        copy.setPaint(new GradientPaint(left, 0, Color.WHITE, left + 70, 0, new Color(255,255,255,0)));
        copy.fillRect(left, 0, 70, getHeight());
        copy.dispose();
      }
    };
    hero.setBorder(BorderFactory.createEmptyBorder(28,28,30,28));
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.weightx = 1;
    c.anchor = GridBagConstraints.LINE_START;
    JLabel brand = StudioTheme.heading(app.getName(),14);
    brand.setIcon(new ImageIcon(getClass().getResource("resources/frameIcon32x32.png")));
    brand.setIconTextGap(10);
    hero.add(brand,c);
    c.insets = new Insets(18,0,16,0);
    JLabel greeting = StudioTheme.heading(text("welcome"),29);
    hero.add(greeting,c);
    JButton create = new JButton(text("create"));
    StudioTheme.primary(create);
    create.addActionListener(e -> app.addHome(app.createHome()));
    JButton open = new JButton(text("open"));
    open.addActionListener(e -> {
      String path = app.getContentManager().showOpenDialog(this,
          prefs.getLocalizedString(HomePane.class, "openHomeDialog.title"), ContentManager.ContentType.SWEET_HOME_3D);
      if (path != null) open(path);
    });
    JPanel actions = new JPanel(new GridLayout(1,2,10,0));
    actions.add(create);
    actions.add(open);
    c.insets = new Insets(0,0,0,0);
    hero.add(actions,c);
    frame.getRootPane().setDefaultButton(create);
    add(hero,BorderLayout.NORTH);

    JPanel body = new JPanel(new BorderLayout(24,16));
    body.setBackground(StudioTheme.CANVAS);
    body.setBorder(BorderFactory.createEmptyBorder(20,28,20,28));
    JPanel files = section(text("recent"));
    empty = new JLabel(text("empty"));
    empty.setForeground(StudioTheme.MUTED);
    recent.setOpaque(false);
    recent.add(empty);
    JPanel list = new JPanel(new BorderLayout());
    list.setOpaque(false);
    list.add(recent,BorderLayout.NORTH);
    files.add(scroll(list));
    boolean newProfile = prefs.getRecentHomes().isEmpty();
    if (newProfile) {
      files.removeAll();
      files.add(StudioTheme.heading(text("recent"),17),BorderLayout.NORTH);
      files.add(empty);
      body.add(files,BorderLayout.NORTH);
    } else {
      body.add(files);
    }
    if (!prefs.getHomeExamples().isEmpty()) {
      JPanel examples = section(text("examples"));
      JPanel cards = new JPanel(new GridLayout(0,1,12,10)) {
        public void doLayout() {
          ((GridLayout)getLayout()).setColumns(newProfile ? Math.max(1,getWidth()/190) : 1);
          super.doLayout();
        }
      };
      cards.setOpaque(false);
      for (HomeDescriptor example : prefs.getHomeExamples()) {
        if (example.getContent() instanceof URLContent url) {
          JButton button = new JButton(example.getName());
          button.setIcon(IconManager.getInstance().getIcon(example.getIcon(), 86, button));
          if (newProfile) {
            button.setHorizontalTextPosition(SwingConstants.CENTER);
            button.setVerticalTextPosition(SwingConstants.BOTTOM);
            button.setPreferredSize(new Dimension(165,145));
          } else {
            button.setHorizontalAlignment(SwingConstants.LEADING);
            button.setPreferredSize(new Dimension(256,106));
          }
          button.setIconTextGap(14);
          button.setToolTipText(example.getName());
          button.addActionListener(e -> controller().newHomeFromExample(url.getURL().toString()));
          cards.add(button);
        }
      }
      JPanel gallery = new JPanel(new BorderLayout()) {
        public Dimension getPreferredSize() {
          int columns = newProfile ? Math.max(1,getWidth()/190) : 1;
          return new Dimension(10, ((cards.getComponentCount()+columns-1)/columns)*(newProfile ? 155 : 116));
        }
      };
      gallery.setOpaque(false);
      gallery.add(cards);
      gallery.addComponentListener(new ComponentAdapter() {
        public void componentResized(ComponentEvent e) { gallery.revalidate(); }
      });
      examples.add(scroll(gallery));
      examples.setPreferredSize(new Dimension(310,300));
      body.add(examples,newProfile ? BorderLayout.CENTER : BorderLayout.LINE_END);
    }
    add(body);
    JPanel footer = new JPanel(new BorderLayout());
    footer.setBorder(BorderFactory.createEmptyBorder(10,24,10,24));
    JCheckBox show = new JCheckBox(text("startup"),prefs.isShowWelcomeOnStartup());
    show.addActionListener(e -> {
      prefs.setShowWelcomeOnStartup(show.isSelected());
      if (app.getHomes().isEmpty()) {
        try {
          prefs.write();
        } catch (RecorderException ex) {
          JOptionPane.showMessageDialog(frame, ex.getLocalizedMessage(), frame.getTitle(), JOptionPane.ERROR_MESSAGE);
        }
      }
    });
    footer.add(show,BorderLayout.LINE_START);
    JButton tour = new JButton(text("tour"));
    tour.addActionListener(e -> SourceForgeSupport.replayTutorial(frame,prefs));
    footer.add(tour,BorderLayout.LINE_END);
    add(footer,BorderLayout.SOUTH);
    Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    // At 200% scale the available desktop may be only 510 logical pixels tall.
    // Keep the first example row and its labels in view without shrinking the controls.
    frame.addComponentListener(new ComponentAdapter() {
      private boolean compact;
      public void componentResized(ComponentEvent event) {
        boolean small = frame.getHeight() < 590;
        if (newProfile && !prefs.getHomeExamples().isEmpty()) {
          files.setVisible(frame.getHeight() >= 490);
        }
        if (small == compact) return;
        compact = small;
        hero.setBorder(BorderFactory.createEmptyBorder(small ? 8 : 28, 28, small ? 8 : 30, 28));
        GridBagLayout layout = (GridBagLayout)hero.getLayout();
        GridBagConstraints constraints = layout.getConstraints(greeting);
        constraints.insets = small ? new Insets(5,0,5,0) : new Insets(18,0,16,0);
        layout.setConstraints(greeting, constraints);
        body.setBorder(BorderFactory.createEmptyBorder(small ? 8 : 20, 28, small ? 8 : 20, 28));
        revalidate();
      }
    });
    frame.setSize(Math.min(960,bounds.width),Math.min(744,bounds.height));
    frame.setMinimumSize(new Dimension(Math.min(660,bounds.width),Math.min(450,bounds.height)));
    frame.setLocationRelativeTo(null);
    if (!newProfile) loadRecent();
  }

  private String text(String name) {
    return prefs.getLocalizedString(WelcomePane.class,name);
  }

  private JPanel section(String title) {
    JPanel section = new JPanel(new BorderLayout(0,12));
    section.setOpaque(false);
    section.add(StudioTheme.heading(title,17),BorderLayout.NORTH);
    return section;
  }

  private JScrollPane scroll(JPanel content) {
    JScrollPane pane = new JScrollPane(content);
    pane.setBorder(BorderFactory.createEmptyBorder());
    pane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    pane.getViewport().setBackground(StudioTheme.CANVAS);
    pane.getVerticalScrollBar().setUnitIncrement(24);
    return pane;
  }

  private HomeController controller() {
    if (opener == null) {
      opener = app.createHomeFrameController(app.createHome()).getHomeController();
    }
    return opener;
  }

  private void open(String path) {
    for (Home home : app.getHomes()) {
      if (path.equals(home.getName())) {
        app.start(new String[] {"-open", path});
        close();
        return;
      }
    }
    controller().open(path);
  }

  private void loadRecent() {
    java.util.List<String> paths = java.util.List.copyOf(prefs.getRecentHomes());
    HomeRecorder recorder = app.getHomeRecorder();
    new SwingWorker<Void,String>() {
      protected Void doInBackground() {
        for (String path : paths) {
          try {
            if (recorder.exists(path)) publish(path);
          } catch (RecorderException ignored) {
            // Unreachable shares should not block the picker.
          }
        }
        return null;
      }
      protected void process(java.util.List<String> paths) {
        recent.remove(empty);
        for (String path : paths) {
          File file = new File(path);
          JButton item = new JButton();
          item.setLayout(new GridLayout(2,1,0,3));
          item.add(StudioTheme.heading(file.getName(),14));
          JLabel folder = new JLabel(file.getParent());
          folder.setForeground(StudioTheme.MUTED);
          item.add(folder);
          item.setPreferredSize(new Dimension(240,60));
          item.getAccessibleContext().setAccessibleName(path);
          item.setToolTipText(path);
          item.addActionListener(e -> open(path));
          recent.add(item);
        }
        recent.revalidate();
        recent.repaint();
      }
    }.execute();
  }

  void showWindow() {
    frame.setVisible(true);
    frame.setState(Frame.NORMAL);
    frame.toFront();
  }

  void close() {
    frame.dispose();
  }
}
