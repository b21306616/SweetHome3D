package com.eteks.sweethome3d;

import java.awt.*;
import java.awt.event.*;
import java.io.File;
import javax.swing.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.HomePane;
import com.eteks.sweethome3d.swing.IconManager;
import com.eteks.sweethome3d.swing.StudioTheme;
import com.eteks.sweethome3d.swing.StudioImages;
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
  private final Image art = StudioImages.interior();
  private HomeController opener;

  WelcomePane(SweetHome3D app) {
    super(new BorderLayout());
    this.app = app;
    this.prefs = app.getUserPreferences();
    this.frame = new JFrame(text("welcome") + " - " + app.getName());
    frame.setName("welcome");
    frame.setIconImages(StudioImages.windowIcons());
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
        // The source already fades to white at the left. Crop only empty space.
        int h = getHeight(), w = Math.min(getWidth(),h*3);
        int left = getWidth()-w;
        Graphics2D copy = (Graphics2D)g.create();
        copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        copy.drawImage(art,left,(h-w/2)/2,w,w/2,null);
        int edge = Math.min(getWidth(),getComponent(2).getX()+getComponent(2).getWidth()+16);
        copy.setPaint(new GradientPaint(edge,0,Color.WHITE,edge+96,0,new Color(255,255,255,0)));
        copy.fillRect(0,0,edge+96,h);
        copy.dispose();
      }
    };
    hero.setBorder(BorderFactory.createEmptyBorder(24,32,28,32));
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.weightx = 1;
    c.anchor = GridBagConstraints.LINE_START;
    JLabel brand = StudioTheme.heading(app.getName(),16);
    brand.setIcon(StudioImages.logo(32));
    brand.setIconTextGap(10);
    hero.add(brand,c);
    c.insets = new Insets(10,0,18,0);
    JLabel greeting = StudioTheme.heading(text("welcome"),36);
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
    create.setIcon(new Icon() {
      public int getIconWidth() { return 18; }
      public int getIconHeight() { return 18; }
      public void paintIcon(Component c,Graphics g,int x,int y) {
        Graphics2D copy = (Graphics2D)g.create();
        copy.setColor(Color.WHITE);
        copy.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        copy.drawLine(x+2,y+9,x+16,y+9);
        copy.drawLine(x+9,y+2,x+9,y+16);
        copy.dispose();
      }
    });
    open.setIcon(StudioImages.action("document-open.png"));
    for (JButton action : new JButton[]{create,open}) {
      action.setIconTextGap(10);
      action.setMargin(new Insets(10,18,10,18));
    }
    JPanel actions = new JPanel(new GridLayout(1,2,12,0));
    actions.add(create);
    actions.add(open);
    c.insets = new Insets(0,0,0,0);
    hero.add(actions,c);
    frame.getRootPane().setDefaultButton(create);
    add(hero,BorderLayout.NORTH);

    boolean newProfile = prefs.getRecentHomes().isEmpty();
    JPanel body = new JPanel(newProfile ? new BorderLayout(24,16) : new GridLayout(1,2,24,0));
    body.setBackground(StudioTheme.CANVAS);
    JPanel files = section(text("recent"));
    empty = new JLabel(text("empty"));
    empty.setForeground(StudioTheme.MUTED);
    recent.setOpaque(false);
    recent.add(empty);
    if (newProfile) {
      files.add(empty);
      body.add(files,BorderLayout.NORTH);
    } else {
      JPanel list = new JPanel(new BorderLayout());
      list.setOpaque(false);
      list.add(recent,BorderLayout.NORTH);
      files.add(scroll(list));
      body.add(files);
    }
    JPanel examples = section(text("examples"));
    if (!prefs.getHomeExamples().isEmpty()) {
      JPanel cards = new JPanel(new GridLayout(0,1,12,12)) {
        public void doLayout() {
          ((GridLayout)getLayout()).setColumns(columns(getWidth()));
          super.doLayout();
        }
      };
      cards.setOpaque(false);
      for (HomeDescriptor example : prefs.getHomeExamples()) {
        if (example.getContent() instanceof URLContent url) {
          JButton button = new ExampleButton(example.getName());
          button.setIcon(IconManager.getInstance().getIcon(example.getIcon(),82,button));
          button.setFont(StudioTheme.type("Segoe UI",14));
          button.setMargin(new Insets(4,6,4,6));
          button.setHorizontalTextPosition(SwingConstants.CENTER);
          button.setVerticalTextPosition(SwingConstants.BOTTOM);
          button.setIconTextGap(6);
          button.setToolTipText(example.getName());
          button.addActionListener(e -> controller().newHomeFromExample(url.getURL().toString()));
          // Keep the original text for accessibility, keyboard search and project selection.
          button.setPreferredSize(new Dimension(150,132));
          cards.add(button);
        }
      }
      JPanel gallery = new JPanel(new BorderLayout()) {
        public Dimension getPreferredSize() {
          int count = columns(getWidth());
          int rows = (cards.getComponentCount()+count-1)/count;
          int cellHeight = Math.max(146,104+2*getFontMetrics(getFont()).getHeight());
          return new Dimension(10,Math.max(0,rows*(cellHeight+12)-12));
        }
      };
      gallery.setOpaque(false);
      gallery.add(cards);
      gallery.addComponentListener(new ComponentAdapter() {
        public void componentResized(ComponentEvent e) { gallery.revalidate(); }
      });
      examples.add(scroll(gallery));
      body.add(examples);
    }
    add(body);
    JPanel footer = new JPanel(new BorderLayout());
    footer.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createMatteBorder(1,0,0,0,StudioTheme.LINE),
        BorderFactory.createEmptyBorder(10,28,10,28)));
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
    tour.setIcon(StudioImages.action("document-new-from-demo.png"));
    tour.setIconTextGap(8);
    tour.addActionListener(e -> SourceForgeSupport.replayTutorial(frame,prefs));
    footer.add(tour,BorderLayout.LINE_END);
    add(footer,BorderLayout.SOUTH);
    Rectangle bounds = StudioTheme.workArea(null);
    // Let the gallery scroll independently. Preserve actions on short displays.
    frame.addComponentListener(new ComponentAdapter() {
      public void componentResized(ComponentEvent event) {
        int available = frame.getContentPane().getWidth()-40;
        actions.setLayout(new GridLayout(1,2,12,0));
        if (actions.getPreferredSize().width > available) {
          actions.setLayout(new GridLayout(2,1,0,4));
        }
        boolean small = frame.getHeight() < 610;
        boolean tiny = frame.getHeight() < 490;
        brand.setVisible(!tiny);
        greeting.setVisible(frame.getHeight() >= 392);
        if (newProfile && examples.getParent() != null) files.setVisible(!small);
        int gap = frame.getHeight() < 392 ? 2 : small ? 8 : 20;
        int side = frame.getWidth() < 750 ? 16 : 32;
        hero.setBorder(BorderFactory.createEmptyBorder(gap,side,gap,side));
        GridBagLayout layout = (GridBagLayout)hero.getLayout();
        GridBagConstraints constraints = layout.getConstraints(greeting);
        constraints.insets = small ? new Insets(0,0,6,0) : new Insets(10,0,18,0);
        layout.setConstraints(greeting,constraints);
        body.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1,0,1,0,StudioTheme.LINE),
            BorderFactory.createEmptyBorder(gap,side,gap,side)));
        footer.setBorder(BorderFactory.createEmptyBorder(small ? 4 : 10,side,small ? 4 : 10,side));
        tour.setIcon(show.getPreferredSize().width+tour.getPreferredSize().width+2*side > frame.getContentPane().getWidth()
            ? null : StudioImages.action("document-new-from-demo.png"));
        revalidate();
      }
    });
    frame.setSize(Math.min(1040,bounds.width),Math.min(780,bounds.height));
    frame.setMinimumSize(new Dimension(Math.min(660,bounds.width),Math.min(450,bounds.height)));
    frame.setLocationRelativeTo(null);
    if (!newProfile) loadRecent();
  }

  private static int columns(int width) {
    // Count the gaps as well as the cards. A long translation mustn't collapse the whole grid.
    return Math.max(1,(width+12)/(192+12));
  }

  /** Wrap long captions without changing the button text used by accessibility and keyboard search. */
  private static final class ExampleButton extends JButton {
    ExampleButton(String name) {
      super(name);
    }

    @Override public void setBounds(int x, int y, int width, int height) {
      if (getWidth() != width) {
        String name = getText();
        FontMetrics metrics = getFontMetrics(getFont());
        int available = width - getInsets().left - getInsets().right;
        String caption = name;
        if (metrics.stringWidth(name) > available) {
          int split = -1;
          int best = Integer.MAX_VALUE;
          for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i+1)) {
            int longest = Math.max(metrics.stringWidth(name.substring(0,i)), metrics.stringWidth(name.substring(i+1)));
            if (longest < best) {
              best = longest;
              split = i;
            }
          }
          if (split > 0) {
            caption = "<html><center>" + escape(name.substring(0,split)) + "<br>"
                + escape(name.substring(split+1)) + "</center></html>";
          }
        }
        javax.swing.plaf.basic.BasicHTML.updateRenderer(this, caption);
      }
      super.setBounds(x,y,width,height);
    }

    private static String escape(String text) {
      return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
    }
  }

  private String text(String name) {
    return prefs.getLocalizedString(WelcomePane.class,name);
  }

  private JPanel section(String title) {
    JPanel section = new JPanel(new BorderLayout(0,12));
    section.setOpaque(false);
    section.add(StudioTheme.heading(title,16),BorderLayout.NORTH);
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
          JLabel filename = StudioTheme.heading(file.getName(),15);
          filename.setIcon(StudioImages.action("project.png"));
          filename.setIconTextGap(8);
          item.add(filename);
          // Keep the closest containing folder visible on narrow recent rows.
          // The tooltip and accessible name retain the complete path.
          String directory = file.getParent();
          JLabel folder = new JLabel(directory) {
            public void setBounds(int x, int y, int width, int height) {
              if (directory != null && width != getWidth()) {
                FontMetrics metrics = getFontMetrics(getFont());
                String pathText = directory;
                int start = 0;
                while (metrics.stringWidth(pathText) > width) {
                  int separator = directory.indexOf(File.separatorChar,start);
                  if (separator < 0) break;
                  pathText = "\u2026" + directory.substring(separator);
                  start = separator + 1;
                }
                setText(pathText);
              }
              super.setBounds(x,y,width,height);
            }
          };
          folder.setForeground(StudioTheme.MUTED);
          folder.setFont(StudioTheme.secondaryFont());
          item.add(folder);
          item.setPreferredSize(new Dimension(240,Math.max(68,item.getPreferredSize().height)));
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
