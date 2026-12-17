package ASCEND;

import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.awt.image.*;
import java.awt.event.*;
import java.util.*;
import java.util.function.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.text.DefaultCaret;
import java.util.List;

public class UI {
    private static final File ASSETS_DIRECTORY = findAssetsDirectory();
    private static final BufferedImage MENU_BACKGROUND = loadMenuBackground();
    private static final BufferedImage GAME_BACKGROUND = loadUiImage(
            "Game",
            "Main.png",
            "Game background error");
    private static final BufferedImage CORRECT_BACKGROUND = loadUiImage(
            "Game",
            "Correct.png",
            "Game background error");
    private static final BufferedImage WRONG_BACKGROUND = loadUiImage(
            "Game",
            "Wrong.png",
            "Game background error");
    private static final BufferedImage GLASSES_BACKGROUND = loadUiImage(
            "Game",
            "Glasses BG.png",
            "Game frame error");
    private static final BufferedImage TAB_BACKGROUND = loadUiImage(
            "Game",
            "Tab BG.png",
            "Game frame error");
    private static final int WINDOW_WIDTH = 1000;
    private static final int WINDOW_HEIGHT = 650;
    private static final double MENU_BUTTON_SCALE = 0.7;
    private static final String OPENING_VIDEO_PLACEHOLDER = new File(
            new File(ASSETS_DIRECTORY, "Videos"),
            "opening-video.mp4").getPath();
    private static final int TRY_TIME_SECONDS = 15;
    private static final float[] BLUR_KERNEL = {
        1 / 256f, 4 / 256f, 6 / 256f, 4 / 256f, 1 / 256f,
        4 / 256f, 16 / 256f, 24 / 256f, 16 / 256f, 4 / 256f,
        6 / 256f, 24 / 256f, 36 / 256f, 24 / 256f, 6 / 256f,
        4 / 256f, 16 / 256f, 24 / 256f, 16 / 256f, 4 / 256f,
        1 / 256f, 4 / 256f, 6 / 256f, 4 / 256f, 1 / 256f
    };
    private static final ConvolveOp BLUR_OPERATION = new ConvolveOp(
            new Kernel(5, 5, BLUR_KERNEL),
            ConvolveOp.EDGE_NO_OP,
            null);
    private static JFrame gameFrame;

    private static void lockWindowSize(JFrame window) {
        window.setResizable(false);
    }

    private static JFrame getGameFrame() {
        if (gameFrame == null) {
            gameFrame = new JFrame("ASCEND");
            gameFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        }
        return gameFrame;
    }

    private static void clearEndSequenceKeyBinding(JFrame window) {
        window.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .remove(KeyStroke.getKeyStroke("ENTER"));
        window.getRootPane().getActionMap().remove("advanceEndSequence");
    }

    private final JFrame frame = getGameFrame();
    private final JLabel imageLabel = new JLabel("", SwingConstants.CENTER);
    private final JLabel progressLabel = new JLabel("", SwingConstants.CENTER);
    private final JLabel triesLabel = new JLabel("Tries: 1", SwingConstants.CENTER);
    private final JLabel timerLabel = new JLabel("Time: 15s", SwingConstants.CENTER);
    private final JTextArea hintText = new JTextArea("Hints for the current image will appear here.");
    private final JButton revealImageButton = new JButton();
    private BufferedImage currentImage;
    private BufferedImage originalImage;
    private BufferedImage cachedDisplayImage;
    private BufferedImage cachedSourceImage;
    private int cachedDisplayWidth;
    private int cachedDisplayHeight;
    private int cachedBlurPasses;
    private int currentBlurPasses;
    private int imageRevealsRemaining;
    private final IntSupplier useImageReveal;
    private boolean currentImageRevealed;
    private Timer imageTimer;
    private int secondsRemaining = TRY_TIME_SECONDS;

    private static File findAssetsDirectory() {
        File assetsDirectory = new File("Assets");
        return assetsDirectory.isDirectory()
                ? assetsDirectory
                : new File("ASCEND", "Assets");
    }

    private static File findUiAsset(String category, String fileName) {
        return new File(
                new File(new File(ASSETS_DIRECTORY, "UI"), category),
                fileName);
    }

    private static BufferedImage loadUiImage(
            String category,
            String fileName,
            String errorTitle) {
        File imageFile = findUiAsset(category, fileName);
        try {
            BufferedImage image = ImageIO.read(imageFile);
            if (image == null) {
                showError(
                        "The UI image could not be decoded: "
                                + imageFile.getAbsolutePath(),
                        errorTitle);
            }
            return image;
        } catch (IOException exception) {
            showError(
                    "Could not load the UI image: "
                            + imageFile.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    errorTitle);
            return null;
        }
    }

    private static BufferedImage loadMenuBackground() {
        File menuImage = new File(new File(ASSETS_DIRECTORY, "UI"), "Menu.jpg");
        try {
            BufferedImage image = ImageIO.read(menuImage);
            if (image == null) {
                showError(
                        "The menu background image could not be decoded: "
                                + menuImage.getAbsolutePath(),
                        "Menu background error");
            }
            return image;
        } catch (IOException exception) {
            showError(
                    "Could not load the menu background image: "
                            + menuImage.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Menu background error");
            return null;
        }
    }

    private static class ImageBackgroundPanel extends JPanel {
        private BufferedImage backgroundImage;

        private ImageBackgroundPanel(BufferedImage backgroundImage, LayoutManager layout) {
            super(layout);
            this.backgroundImage = backgroundImage;
            setOpaque(false);
        }

        private void setBackgroundImage(BufferedImage backgroundImage) {
            this.backgroundImage = backgroundImage;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (backgroundImage == null) {
                return;
            }
            Graphics2D canvas = (Graphics2D) graphics.create();
            try {
                canvas.setRenderingHint(
                        RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                canvas.drawImage(
                        backgroundImage,
                        0,
                        0,
                        getWidth(),
                        getHeight(),
                        null);
            } finally {
                canvas.dispose();
            }
        }
    }

    private static final class MenuBackgroundPanel extends JPanel {
        private MenuBackgroundPanel() {
            super(new GridBagLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(24, 36, 24, 36));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D canvas = (Graphics2D) graphics.create();
            try {
                canvas.setRenderingHint(
                        RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                if (MENU_BACKGROUND != null) {
                    canvas.drawImage(
                            MENU_BACKGROUND,
                            0,
                            0,
                            getWidth(),
                            getHeight(),
                            null);
                } else {
                    canvas.setColor(new Color(18, 24, 32));
                    canvas.fillRect(0, 0, getWidth(), getHeight());
                }
                canvas.setColor(new Color(18, 24, 32, 80));
                canvas.fillRect(0, 0, getWidth(), getHeight());
            } finally {
                canvas.dispose();
            }
        }
    }

    private static final class TutorialPage {
        private final String characterKey;
        private final String characterName;
        private final String text;

        private TutorialPage(String characterKey, String characterName, String text) {
            this.characterKey = characterKey;
            this.characterName = characterName;
            this.text = text;
        }
    }

    private static final class CharacterDialoguePanel extends JPanel {
        private final JTextArea dialogue = new JTextArea();
        private final JLabel characterLabel = new JLabel("", SwingConstants.CENTER);
        private final JLabel characterImage = new JLabel("", SwingConstants.CENTER);
        private Timer typingTimer;
        private String pageText = "";
        private int displayedCodePoints;
        private int totalCodePoints;

        private CharacterDialoguePanel(Color background) {
            super(new BorderLayout(12, 0));
            setOpaque(true);
            setBackground(background);
            setBorder(
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(new Color(33, 190, 170), 2),
                            BorderFactory.createEmptyBorder(10, 12, 10, 12)));

            dialogue.setFont(dialogue.getFont().deriveFont(18f));
            dialogue.setLineWrap(true);
            dialogue.setWrapStyleWord(true);
            dialogue.setEditable(false);
            dialogue.setFocusable(false);
            dialogue.setOpaque(true);
            dialogue.setBackground(background);
            dialogue.setForeground(Color.WHITE);
            dialogue.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
            dialogue.setCaretPosition(0);
            dialogue.setCaretColor(background);
            ((DefaultCaret) dialogue.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

            characterLabel.setForeground(Color.WHITE);
            characterLabel.setFont(characterLabel.getFont().deriveFont(Font.BOLD, 20f));
            characterImage.setPreferredSize(new Dimension(150, 150));
            characterImage.setMinimumSize(new Dimension(150, 150));
            characterImage.setMaximumSize(new Dimension(150, 150));

            JPanel characterPanel = new JPanel();
            characterPanel.setOpaque(false);
            characterPanel.setLayout(new BoxLayout(characterPanel, BoxLayout.Y_AXIS));
            characterImage.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);
            characterLabel.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);
            characterPanel.add(characterImage);
            characterPanel.add(Box.createVerticalStrut(4));
            characterPanel.add(characterLabel);

            add(characterPanel, BorderLayout.WEST);
            add(createTextScrollPane(dialogue), BorderLayout.CENTER);
            typingTimer = new Timer(25, event -> {
                int currentOffset = pageText.offsetByCodePoints(0, displayedCodePoints);
                displayedCodePoints++;
                int nextOffset = pageText.offsetByCodePoints(0, displayedCodePoints);
                dialogue.append(pageText.substring(currentOffset, nextOffset));
                if (displayedCodePoints >= totalCodePoints) {
                    typingTimer.stop();
                }
            });
        }

        private void showPage(TutorialPage page) {
            typingTimer.stop();
            pageText = page.text;
            displayedCodePoints = 0;
            totalCodePoints = pageText.codePointCount(0, pageText.length());
            dialogue.setText("");
            characterLabel.setText(page.characterName == null ? "" : page.characterName);
            BufferedImage portrait = loadCharacterImage(page.characterKey);
            if (portrait != null) {
                characterImage.setIcon(new ImageIcon(
                        scaleCharacterImage(portrait, 150, 150)));
                characterImage.setVisible(true);
            } else {
                characterImage.setIcon(null);
                characterImage.setVisible(page.characterKey != null);
            }
            if (totalCodePoints > 0) {
                typingTimer.start();
            }
        }

        private boolean finishTyping() {
            if (!typingTimer.isRunning()) {
                return false;
            }
            typingTimer.stop();
            displayedCodePoints = totalCodePoints;
            dialogue.setText(pageText);
            return true;
        }

        private void stopTyping() {
            typingTimer.stop();
        }
    }

    private static TutorialPage[] loadCharacterPages(String fileName, String purpose) {
        File tutorialFile = new File(new File(ASSETS_DIRECTORY, "Text"), fileName);
        if (!tutorialFile.isFile()) {
            showError(
                    "The " + purpose + " file could not be found: "
                            + tutorialFile.getAbsolutePath(),
                    purpose + " file error");
            return null;
        }

        try {
            String tutorialText = String.join(
                    "\n",
                    Files.readAllLines(tutorialFile.toPath(), StandardCharsets.UTF_8));
            TutorialPage[] pages = Arrays.stream(tutorialText.split("@"))
                    .map(String::trim)
                    .filter(page -> !page.isEmpty())
                    .map(UI::parseTutorialPage)
                    .toArray(TutorialPage[]::new);
            if (pages.length == 0) {
                showError(
                        "The " + purpose + " file does not contain any pages: "
                                + tutorialFile.getAbsolutePath(),
                        purpose + " file error");
                return null;
            }
            return pages;
        } catch (IOException exception) {
            showError(
                    "Could not read " + tutorialFile.getAbsolutePath() + ": "
                            + exception.getMessage(),
                    purpose + " file error");
            return null;
        }
    }

    private static TutorialPage parseTutorialPage(String page) {
        String characterKey = null;
        String characterName = null;
        String text = page;
        if (page.startsWith("[") && page.indexOf(']') >= 0) {
            int directiveEnd = page.indexOf(']');
            String directive = page.substring(1, directiveEnd).trim();
            text = page.substring(directiveEnd + 1).trim();
            if (directive.toLowerCase(Locale.ROOT).startsWith("character:")) {
                String value = directive.substring("character:".length()).trim();
                String[] parts = value.split("\\|", 2);
                characterKey = parts[0].trim();
                characterName = parts.length == 2
                        ? parts[1].trim()
                        : parts[0].trim();
            }
        }
        return new TutorialPage(characterKey, characterName, text);
    }

    private static BufferedImage loadCharacterImage(String characterKey) {
        if (characterKey == null || characterKey.isEmpty()) {
            return null;
        }
        File charactersDirectory = new File(
                new File(ASSETS_DIRECTORY, "UI"),
                "characters");
        File[] files = charactersDirectory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    String fileName = file.getName();
                    int extensionIndex = fileName.lastIndexOf('.');
                    String baseName = extensionIndex >= 0
                            ? fileName.substring(0, extensionIndex)
                            : fileName;
                    if (baseName.equalsIgnoreCase(characterKey)) {
                        try {
                            return ImageIO.read(file);
                        } catch (IOException exception) {
                            return null;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static BufferedImage scaleCharacterImage(
            BufferedImage image,
            int width,
            int height) {
        int left = image.getWidth();
        int top = image.getHeight();
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) > 16) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }

        if (right < left || bottom < top) {
            return scaleImage(image, width, height);
        }

        int cropWidth = right - left + 1;
        int cropHeight = bottom - top + 1;
        double scale = Math.min(
                (double) width / cropWidth,
                (double) height / cropHeight);
        int scaledWidth = Math.max(1, (int) Math.round(cropWidth * scale));
        int scaledHeight = Math.max(1, (int) Math.round(cropHeight * scale));
        BufferedImage scaledImage = new BufferedImage(
                width,
                height,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaledImage.createGraphics();
        graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(
                image,
                (width - scaledWidth) / 2,
                (height - scaledHeight) / 2,
                (width + scaledWidth) / 2,
                (height + scaledHeight) / 2,
                left,
                top,
                right + 1,
                bottom + 1,
                null);
        graphics.dispose();
        return scaledImage;
    }

    public static void showTutorial(Runnable startAction, Runnable menuAction) {
        TutorialPage[] pages = loadCharacterPages("tutorial.txt", "Tutorial");
        if (pages == null) {
            menuAction.run();
            return;
        }

        JFrame tutorialFrame = new JFrame("ASCEND Tutorial");
        tutorialFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Color background = new Color(18, 24, 32);
        Color accent = new Color(33, 190, 170);
        CharacterDialoguePanel dialoguePanel = new CharacterDialoguePanel(background);
        dialoguePanel.setPreferredSize(new Dimension(0, 170));

        JPanel centerPanel = new JPanel(new BorderLayout(0, 12));
        centerPanel.setOpaque(false);
        centerPanel.add(dialoguePanel, BorderLayout.SOUTH);

        JLabel progressLabel = new JLabel("", SwingConstants.CENTER);
        progressLabel.setForeground(Color.LIGHT_GRAY);
        JButton continueButton = new JButton();
        continueButton.setFont(continueButton.getFont().deriveFont(Font.BOLD, 16f));
        continueButton.setBackground(accent);
        continueButton.setForeground(Color.BLACK);
        continueButton.setFocusPainted(false);

        JButton menuButton = new JButton("Menu");
        JButton skipButton = new JButton("Skip Tutorial");
        JPanel actions = new JPanel(new BorderLayout(12, 0));
        actions.setOpaque(false);
        actions.add(menuButton, BorderLayout.WEST);
        actions.add(skipButton, BorderLayout.CENTER);
        actions.add(continueButton, BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(background);
        content.add(progressLabel, BorderLayout.NORTH);
        content.add(centerPanel, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        content.setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));

        Runnable finishTutorial = () -> {
            dialoguePanel.stopTyping();
            tutorialFrame.dispose();
            startAction.run();
        };
        int[] currentPage = {0};
        Runnable showPage = () -> {
            dialoguePanel.showPage(pages[currentPage[0]]);
        };
        Runnable advance = () -> {
            if (dialoguePanel.finishTyping()) {
                return;
            }
            currentPage[0]++;
            if (currentPage[0] >= pages.length) {
                finishTutorial.run();
                return;
            }

            showPage.run();
            progressLabel.setText(
                    "Tutorial " + (currentPage[0] + 1) + " of " + pages.length);
            continueButton.setText(
                    currentPage[0] == pages.length - 1 ? "Start game (Enter)" : "Continue (Enter)");
        };
        continueButton.addActionListener(event -> advance.run());
        skipButton.addActionListener(event -> finishTutorial.run());
        menuButton.addActionListener(event -> {
            dialoguePanel.stopTyping();
            tutorialFrame.dispose();
            menuAction.run();
        });
        tutorialFrame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ENTER"), "advanceTutorial");
        tutorialFrame.getRootPane().getActionMap().put("advanceTutorial",
                new AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        advance.run();
                    }
                });

        showPage.run();
        progressLabel.setText("Tutorial 1 of " + pages.length);
        continueButton.setText(pages.length == 1 ? "Start game (Enter)" : "Continue (Enter)");
        tutorialFrame.setContentPane(content);
        tutorialFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(tutorialFrame);
        tutorialFrame.setLocationRelativeTo(null);
        tutorialFrame.setVisible(true);
    }

    public static void showOpeningVideo(
            Runnable continueAction,
            Runnable skipTutorialAction,
            Runnable menuAction) {
        JFrame openingFrame = new JFrame("ASCEND - Opening Video");
        openingFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(new Color(18, 24, 32));
        content.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        JLabel title = new JLabel("ASCEND", SwingConstants.CENTER);
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 32f));

        JPanel videoPlaceholder = new JPanel(new GridBagLayout());
        videoPlaceholder.setBackground(Color.BLACK);
        JLabel placeholderText = new JLabel(
                "<html><div style='text-align:center'>OPENING VIDEO PLACEHOLDER<br>"
                + "Add the opening video here:<br>"
                + OPENING_VIDEO_PLACEHOLDER
                + "</div></html>",
                SwingConstants.CENTER);
        placeholderText.setForeground(Color.WHITE);
        placeholderText.setFont(placeholderText.getFont().deriveFont(Font.BOLD, 24f));
        videoPlaceholder.add(placeholderText);

        JButton continueButton = new JButton("Continue to Tutorial");
        continueButton.addActionListener(event -> {
            openingFrame.dispose();
            continueAction.run();
        });

        JButton menuButton = new JButton("Menu");
        menuButton.addActionListener(event -> {
            openingFrame.dispose();
            menuAction.run();
        });
        JButton skipButton = new JButton("Skip Tutorial");
        skipButton.addActionListener(event -> {
            openingFrame.dispose();
            skipTutorialAction.run();
        });
        JPanel actions = new JPanel(new BorderLayout(12, 0));
        actions.setOpaque(false);
        actions.add(menuButton, BorderLayout.WEST);
        actions.add(skipButton, BorderLayout.CENTER);
        actions.add(continueButton, BorderLayout.EAST);

        content.add(title, BorderLayout.NORTH);
        content.add(videoPlaceholder, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        openingFrame.setContentPane(content);
        openingFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(openingFrame);
        openingFrame.setLocationRelativeTo(null);
        openingFrame.setVisible(true);
    }

    public static void showMenu(
            Runnable playAction,
            Runnable continueAction,
            boolean canContinue,
            Runnable chooseLevelAction,
            Runnable devModeAction,
            Runnable exitAction) {
        JFrame menuFrame = new JFrame("ASCEND");
        menuFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JButton playButton = createMenuImageButton(
                "New.png", "New Game", () -> {
                    menuFrame.dispose();
                    playAction.run();
                });
        JButton continueButton = createMenuImageButton(
                "Continue.png", "Continue", () -> {
                    menuFrame.dispose();
                    continueAction.run();
                });
        if (continueButton != null) {
            continueButton.setEnabled(canContinue);
            if (!canContinue) {
                continueButton.setToolTipText("No campaign progress to continue");
            }
        }
        JButton chooseLevelButton = createMenuImageButton(
                "Archive.png", "Archive", () -> {
                    menuFrame.dispose();
                    chooseLevelAction.run();
                });
        JButton devModeButton = createMenuImageButton(
                "Dev.png", "Developer tools", () -> {
                    menuFrame.dispose();
                    devModeAction.run();
                });
        JButton exitButton = createMenuImageButton(
                "Exit.png", "Exit", () -> {
                    menuFrame.dispose();
                    exitAction.run();
                });

        JPanel buttonsPanel = new JPanel();
        buttonsPanel.setLayout(new BoxLayout(buttonsPanel, BoxLayout.Y_AXIS));
        buttonsPanel.setOpaque(false);
        addMenuButton(buttonsPanel, playButton, 8);
        addMenuButton(buttonsPanel, continueButton, 8);
        addMenuButton(buttonsPanel, chooseLevelButton, 8);
        addMenuButton(buttonsPanel, exitButton, 8);

        JPanel devButtonPanel = new JPanel();
        devButtonPanel.setLayout(new BoxLayout(devButtonPanel, BoxLayout.Y_AXIS));
        devButtonPanel.setOpaque(false);
        addMenuButton(devButtonPanel, devModeButton, 8);

        JPanel menuPanel = new MenuBackgroundPanel();
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.anchor = GridBagConstraints.EAST;
        constraints.weightx = 1;
        constraints.weighty = 1;
        menuPanel.add(buttonsPanel, constraints);

        boolean[] devModeEnabled = {false};
        menuFrame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("control S"), "toggleDevMode");
        menuFrame.getRootPane().getActionMap().put(
                "toggleDevMode",
                new AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        devModeEnabled[0] = !devModeEnabled[0];
                        if (devModeEnabled[0]) {
                            buttonsPanel.add(devButtonPanel);
                        } else {
                            buttonsPanel.remove(devButtonPanel);
                        }
                        buttonsPanel.revalidate();
                        buttonsPanel.repaint();
                    }
                });

        menuFrame.setContentPane(menuPanel);
        menuFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(menuFrame);
        menuFrame.setLocationRelativeTo(null);
        menuFrame.setVisible(true);
    }

    private static JButton createMenuImageButton(
            String imageName,
            String accessibleName,
            Runnable action) {
        JButton button = createImageButton(
                imageName,
                accessibleName,
                0,
                0,
                null,
                action);
        if (button != null) {
            button.setAlignmentX(Component.RIGHT_ALIGNMENT);
        }
        return button;
    }

    private static JButton createImageButton(
            String imageName,
            String accessibleName,
            int targetWidth,
            int targetHeight,
            String overlayText,
            Runnable action) {
        File imageFile = findUiAsset("Buttons", imageName);
        BufferedImage image;
        try {
            image = ImageIO.read(imageFile);
            if (image == null) {
                showError(
                        "The menu button image could not be decoded: "
                                + imageFile.getAbsolutePath(),
                        "Menu button error");
                return null;
            }
        } catch (IOException exception) {
            showError(
                    "Could not load the menu button image: "
                            + imageFile.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Menu button error");
            return null;
        }

        int imageWidth = targetWidth > 0
                ? targetWidth
                : Math.max(1, (int) Math.round(image.getWidth() * MENU_BUTTON_SCALE));
        int imageHeight = targetHeight > 0
                ? targetHeight
                : Math.max(1, (int) Math.round(image.getHeight() * MENU_BUTTON_SCALE));
        BufferedImage displayImage = scaleImage(image, imageWidth, imageHeight);
        JButton button = new JButton(new ImageIcon(displayImage));
        if (overlayText != null && !overlayText.isEmpty()) {
            button.setText(overlayText);
            button.setHorizontalTextPosition(SwingConstants.CENTER);
            button.setVerticalTextPosition(SwingConstants.CENTER);
            button.setForeground(Color.WHITE);
            button.setFont(button.getFont().deriveFont(Font.BOLD, 15f));
        }
        button.setName(accessibleName);
        button.getAccessibleContext().setAccessibleName(accessibleName);
        button.setToolTipText(accessibleName);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setMargin(new Insets(0, 0, 0, 0));
        button.setRolloverEnabled(true);
        button.setRolloverIcon(new ImageIcon(createMenuButtonOverlay(
                displayImage,
                new Color(90, 235, 255),
                0.35f)));
        button.setPressedIcon(new ImageIcon(createMenuButtonOverlay(
                displayImage,
                new Color(30, 190, 220),
                0.55f)));
        button.setAlignmentX(Component.CENTER_ALIGNMENT);
        button.setPreferredSize(new Dimension(imageWidth, imageHeight));
        button.setMinimumSize(button.getPreferredSize());
        button.setMaximumSize(button.getPreferredSize());
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> action.run());
        return button;
    }

    private static BufferedImage createMenuButtonOverlay(
            BufferedImage image,
            Color color,
            float opacity) {
        BufferedImage overlay = new BufferedImage(
                image.getWidth(),
                image.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = overlay.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
            graphics.setComposite(AlphaComposite.SrcAtop.derive(opacity));
            graphics.setColor(color);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        } finally {
            graphics.dispose();
        }
        return overlay;
    }

    private static void addMenuButton(JPanel panel, JButton button, int spacing) {
        if (button == null) {
            return;
        }
        if (panel.getComponentCount() > 0) {
            panel.add(Box.createVerticalStrut(spacing));
        }
        panel.add(button);
    }

    private static JScrollPane createTextScrollPane(JTextArea textArea) {
        JScrollPane scrollPane = new JScrollPane(
                textArea,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        return scrollPane;
    }

    public static void showDevMode(
            File levelDirectory,
            BooleanSupplier resetAction,
            Runnable backAction) {
        JFrame devFrame = new JFrame("ASCEND - Dev Mode");
        devFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Color background = new Color(18, 24, 32);
        Color accent = new Color(33, 190, 170);
        JLabel title = new JLabel("DEV MODE", SwingConstants.CENTER);
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 32f));
        JLabel state = new JLabel("", SwingConstants.CENTER);
        state.setForeground(Color.LIGHT_GRAY);
        JButton levelOverrideButton = new JButton();
        levelOverrideButton.setFont(levelOverrideButton.getFont().deriveFont(Font.BOLD, 18f));
        levelOverrideButton.setBackground(accent);
        levelOverrideButton.setForeground(Color.BLACK);
        levelOverrideButton.setFocusPainted(false);
        JButton resetButton = new JButton("Reset Progress");
        resetButton.setFont(resetButton.getFont().deriveFont(Font.BOLD, 18f));
        JButton editAnswersButton = new JButton("Edit Level Answers");
        editAnswersButton.setFont(editAnswersButton.getFont().deriveFont(Font.BOLD, 18f));
        editAnswersButton.setBackground(accent);
        editAnswersButton.setForeground(Color.BLACK);
        editAnswersButton.setFocusPainted(false);
        JButton backButton = new JButton("Back to Main Menu");
        List<File> campaignLevels = Gameloop.getCampaignLevels(levelDirectory);
        int correctCount = Gameloop.getCampaignCorrectAnswerCount(campaignLevels);
        String[] finaleNames = {
            "Perfect Finale",
            "All Incorrect Finale",
            "Imperfect Quiz Finale",
            "Unanswered Finale (5+)"
        };
        JPanel endingButtons = new JPanel(new GridLayout(2, 2, 8, 8));
        endingButtons.setOpaque(false);
        for (int i = 0; i < finaleNames.length; i++) {
            final int finaleIndex = i;
            JButton endingButton = new JButton("Skip to Ending " + (i + 1));
            endingButton.setFont(endingButton.getFont().deriveFont(Font.BOLD, 14f));
            endingButton.setBackground(accent);
            endingButton.setForeground(Color.BLACK);
            endingButton.setFocusPainted(false);
            endingButton.setToolTipText(finaleNames[i]);
            endingButton.addActionListener(event -> {
                devFrame.dispose();
                showAutoplayEnding(
                        finaleIndex,
                        correctCount,
                        campaignLevels.size(),
                        () -> showDevMode(levelDirectory, resetAction, backAction));
            });
            endingButtons.add(endingButton);
        }

        Runnable refreshState = () -> {
            boolean unlocked = Gameloop.areAllLevelsUnlockedInDevMode(levelDirectory);
            boolean locked = Gameloop.areAllLevelsLockedInDevMode(levelDirectory);
            levelOverrideButton.setText(unlocked ? "Lock All Levels" : "Unlock All Levels");
            state.setText(unlocked
                    ? "All image levels are unlocked."
                    : locked
                            ? "All image levels are locked."
                            : "Normal level progression is active.");
        };
        levelOverrideButton.addActionListener(event -> {
            boolean unlockAll = !Gameloop.areAllLevelsUnlockedInDevMode(levelDirectory);
            if (Gameloop.setDevLevelOverride(levelDirectory, unlockAll)) {
                refreshState.run();
            }
        });
        resetButton.addActionListener(event -> {
            int choice = JOptionPane.showConfirmDialog(
                    devFrame,
                    "Reset progress for this media folder? This relocks all levels and clears finale results.",
                    "Reset Progress",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (choice == JOptionPane.YES_OPTION && resetAction.getAsBoolean()) {
                refreshState.run();
                showMessage("Progress reset. The tutorial and levels are locked again.", "Progress Reset");
            }
        });
        editAnswersButton.addActionListener(event ->
                showAnswerEditor(devFrame, levelDirectory));
        backButton.addActionListener(event -> {
            devFrame.dispose();
            backAction.run();
        });
        refreshState.run();

        JPanel buttons = new JPanel();
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.Y_AXIS));
        buttons.setOpaque(false);
        buttons.add(levelOverrideButton);
        buttons.add(Box.createVerticalStrut(8));
        buttons.add(resetButton);
        buttons.add(Box.createVerticalStrut(8));
        buttons.add(editAnswersButton);
        buttons.add(Box.createVerticalStrut(8));
        buttons.add(backButton);
        buttons.add(Box.createVerticalStrut(16));
        JLabel endingLabel = new JLabel("Skip to campaign ending:", SwingConstants.CENTER);
        endingLabel.setForeground(Color.WHITE);
        endingLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        buttons.add(endingLabel);
        buttons.add(Box.createVerticalStrut(8));
        endingButtons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        buttons.add(endingButtons);
        JPanel content = new JPanel(new GridBagLayout());
        content.setBackground(background);
        content.setBorder(BorderFactory.createEmptyBorder(36, 48, 36, 48));
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1;
        constraints.insets = new Insets(0, 0, 24, 0);
        content.add(title, constraints);
        constraints.gridy = 1;
        constraints.insets = new Insets(0, 0, 30, 0);
        content.add(state, constraints);
        constraints.gridy = 2;
        constraints.insets = new Insets(0, 0, 0, 0);
        content.add(buttons, constraints);

        devFrame.setContentPane(content);
        devFrame.setSize(640, 500);
        lockWindowSize(devFrame);
        devFrame.setLocationRelativeTo(null);
        devFrame.setVisible(true);
    }

    private static void showAnswerEditor(JFrame owner, File levelDirectory) {
        List<File> levels = Gameloop.getCampaignLevels(levelDirectory);
        if (levels.isEmpty()) {
            showMessage("No image or music levels were found.", "Edit Level Answers");
            return;
        }

        JDialog editor = new JDialog(owner, "Edit Level Answers", true);
        editor.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        editor.setLayout(new BorderLayout(12, 12));

        JComboBox<File> levelBox = new JComboBox<>(levels.toArray(new File[0]));
        levelBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    JList<?> list,
                    Object value,
                    int index,
                    boolean isSelected,
                    boolean hasFocus) {
                java.awt.Component component = super.getListCellRendererComponent(
                        list, value, index, isSelected, hasFocus);
                if (value instanceof File) {
                    int levelIndex = levels.indexOf(value) + 1;
                    setText("Level " + levelIndex + " - " + ((File) value).getName());
                }
                return component;
            }
        });

        JRadioButton acceptButton = new JRadioButton("Accept");
        JRadioButton rejectButton = new JRadioButton("Reject");
        ButtonGroup answerGroup = new ButtonGroup();
        answerGroup.add(acceptButton);
        answerGroup.add(rejectButton);

        Runnable loadAnswer = () -> {
            File selected = (File) levelBox.getSelectedItem();
            Boolean answer = Gameloop.getCorrectAnswer(selected);
            acceptButton.setSelected(Boolean.TRUE.equals(answer));
            rejectButton.setSelected(Boolean.FALSE.equals(answer));
        };
        levelBox.addActionListener(event -> loadAnswer.run());
        loadAnswer.run();

        JPanel form = new JPanel();
        form.setLayout(new GridLayout(3, 1, 8, 8));
        form.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        form.add(new JLabel("Level"));
        form.add(levelBox);
        JPanel choices = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 4));
        choices.add(acceptButton);
        choices.add(rejectButton);
        form.add(choices);

        JButton saveButton = new JButton("Save Answer");
        JButton closeButton = new JButton("Close");
        saveButton.addActionListener(event -> {
            File selected = (File) levelBox.getSelectedItem();
            if (selected != null
                    && Gameloop.setCorrectAnswer(selected, acceptButton.isSelected())) {
                showMessage(
                        selected.getName() + " now uses "
                                + (acceptButton.isSelected() ? "Accept" : "Reject")
                                + " as the correct answer.",
                        "Answer Saved");
            }
        });
        closeButton.addActionListener(event -> editor.dispose());

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(saveButton);
        actions.add(closeButton);
        editor.add(form, BorderLayout.CENTER);
        editor.add(actions, BorderLayout.SOUTH);
        editor.setSize(520, 220);
        editor.setResizable(false);
        editor.setLocationRelativeTo(owner);
        editor.setVisible(true);
    }

    public static void showLevelPicker(
            List<File> levels,
            boolean tutorialCompleted,
            Runnable tutorialAction,
            boolean[] unlockedFinales,
            BiConsumer<Integer, String> finaleAction,
            BiConsumer<File, Integer> selectAction,
            Runnable backAction) {
        JFrame levelFrame = new JFrame("ASCEND - Archive");
        levelFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Color background = new Color(18, 24, 32);
        Color accent = new Color(33, 190, 170);
        JLabel title = new JLabel("Archive", SwingConstants.CENTER);
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 32f));
        JLabel instruction = new JLabel(
                "Finish a level to unlock the next one, regardless of your answer.",
                SwingConstants.CENTER);
        instruction.setForeground(Color.LIGHT_GRAY);

        JPanel levelList = new JPanel(new GridLayout(0, 1, 0, 10));
        levelList.setBackground(background);
        if (levels.isEmpty()) {
            JLabel noLevels = new JLabel("No campaign levels are available.", SwingConstants.CENTER);
            noLevels.setForeground(Color.LIGHT_GRAY);
            levelList.add(noLevels);
        } else {
            JButton tutorialButton = new JButton(tutorialCompleted
                    ? "Tutorial  -  Completed (click to replay)"
                    : "Tutorial  -  Start here");
            tutorialButton.setFont(tutorialButton.getFont().deriveFont(Font.BOLD, 16f));
            tutorialButton.setBackground(accent);
            tutorialButton.setForeground(Color.BLACK);
            tutorialButton.setFocusPainted(false);
            tutorialButton.addActionListener(event -> {
                levelFrame.dispose();
                tutorialAction.run();
            });
            levelList.add(tutorialButton);

            int unlockedCount = Gameloop.getUnlockedLevelCount(levels);
            for (int i = 0; i < levels.size(); i++) {
                File image = levels.get(i);
                int levelIndex = i;
                boolean unlocked = i < unlockedCount;
                String levelName = "Level " + (i + 1);
                JButton levelButton = new JButton(
                        unlocked ? levelName : levelName + "  [LOCKED]");
                levelButton.setFont(levelButton.getFont().deriveFont(Font.BOLD, 16f));
                levelButton.setBackground(accent);
                levelButton.setForeground(Color.BLACK);
                levelButton.setFocusPainted(false);
                levelButton.setEnabled(unlocked);
                levelButton.addActionListener(event -> {
                    levelFrame.dispose();
                    selectAction.accept(image, levelIndex);
                });

                levelList.add(levelButton);
            }

            String[] finaleNames = {
                "Perfect Finale  -  All answers correct",
                "All Incorrect Finale  -  No answers correct",
                "Imperfect Quiz Finale  -  Some answers correct",
                "Unanswered Finale  -  5 or more unanswered images"
            };
            boolean hasAchievedFinale = false;
            for (int i = 0; i < finaleNames.length; i++) {
                if (!unlockedFinales[i]) {
                    continue;
                }

                hasAchievedFinale = true;
                final int finaleIndex = i;
                JButton finaleButton = new JButton(finaleNames[i]);
                finaleButton.setFont(finaleButton.getFont().deriveFont(Font.BOLD, 16f));
                finaleButton.setBackground(accent);
                finaleButton.setForeground(Color.BLACK);
                finaleButton.setFocusPainted(false);
                finaleButton.addActionListener(event -> {
                    levelFrame.dispose();
                    finaleAction.accept(finaleIndex, finaleNames[finaleIndex]);
                });
                levelList.add(finaleButton);
            }
            if (!hasAchievedFinale) {
                JLabel noFinale = new JLabel(
                        "Complete the campaign to unlock its ending.",
                        SwingConstants.CENTER);
                noFinale.setForeground(Color.LIGHT_GRAY);
                levelList.add(noFinale);
            }
        }

        JScrollPane levelScroll = new JScrollPane(levelList);
        levelScroll.setBorder(BorderFactory.createEmptyBorder());
        levelScroll.getViewport().setBackground(background);

        JButton backButton = new JButton("Back");
        backButton.addActionListener(event -> {
            levelFrame.dispose();
            backAction.run();
        });

        JPanel header = new JPanel(new BorderLayout(0, 8));
        header.setBackground(background);
        header.add(title, BorderLayout.NORTH);
        instruction.setText(levels.isEmpty()
                ? "Add images to your image folder or MP3 files to the Audio folder."
                : "Finish each campaign level to unlock the next. Autoplay continues regardless of answers; "
                + "Played Levels lets you replay levels you have viewed.");
        header.add(instruction, BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(background);
        content.setBorder(BorderFactory.createEmptyBorder(28, 36, 28, 36));
        content.add(header, BorderLayout.NORTH);
        content.add(levelScroll, BorderLayout.CENTER);
        content.add(backButton, BorderLayout.SOUTH);

        levelFrame.setContentPane(content);
        levelFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(levelFrame);
        levelFrame.setLocationRelativeTo(null);
        levelFrame.setVisible(true);
    }

    public static void showPlayedLevels(
            List<File> playedLevels,
            Consumer<File> selectAction,
            Runnable backAction) {
        JFrame playedFrame = new JFrame("ASCEND - Played Levels");
        playedFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Color background = new Color(18, 24, 32);
        Color accent = new Color(33, 190, 170);
        JLabel title = new JLabel("PLAYED LEVELS", SwingConstants.CENTER);
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 30f));

        JPanel levelList = new JPanel(new GridLayout(0, 1, 0, 10));
        levelList.setBackground(background);
        if (playedLevels.isEmpty()) {
            JLabel emptyMessage = new JLabel(
                    "You have not played any levels yet.",
                    SwingConstants.CENTER);
            emptyMessage.setForeground(Color.LIGHT_GRAY);
            levelList.add(emptyMessage);
        } else {
            for (int i = 0; i < playedLevels.size(); i++) {
                File level = playedLevels.get(i);
                JButton levelButton = new JButton("Level " + (i + 1));
                levelButton.setFont(levelButton.getFont().deriveFont(Font.BOLD, 16f));
                levelButton.setBackground(accent);
                levelButton.setForeground(Color.BLACK);
                levelButton.setFocusPainted(false);
                levelButton.addActionListener(event -> {
                    playedFrame.dispose();
                    selectAction.accept(level);
                });
                levelList.add(levelButton);
            }
        }

        JScrollPane levelScroll = new JScrollPane(levelList);
        levelScroll.setBorder(BorderFactory.createEmptyBorder());
        levelScroll.getViewport().setBackground(background);

        JButton backButton = new JButton("Back to Levels");
        backButton.addActionListener(event -> {
            playedFrame.dispose();
            backAction.run();
        });

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(background);
        content.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));
        content.add(title, BorderLayout.NORTH);
        content.add(levelScroll, BorderLayout.CENTER);
        content.add(backButton, BorderLayout.SOUTH);
        playedFrame.setContentPane(content);
        playedFrame.setSize(560, 480);
        lockWindowSize(playedFrame);
        playedFrame.setLocationRelativeTo(null);
        playedFrame.setVisible(true);
    }

    public UI(
            Runnable approveAction,
            Runnable disapproveAction,
            Runnable timeExpiredAction,
            Runnable returnToMenu,
            Runnable returnToLevels,
            Runnable restartAction,
            int imageRevealsRemaining,
            IntSupplier useImageReveal) {
        this.imageRevealsRemaining = imageRevealsRemaining;
        this.useImageReveal = useImageReveal;
        frame.setTitle("ASCEND Image Review");
        clearEndSequenceKeyBinding(frame);
        frame.getContentPane().removeAll();
        JPanel gameScreen = new ImageBackgroundPanel(
                GAME_BACKGROUND,
                new BorderLayout(12, 8));
        gameScreen.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));
        imageTimer = new Timer(1000, event -> {
            secondsRemaining--;
            timerLabel.setText("Time: " + secondsRemaining + "s");
            if (secondsRemaining == 0) {
                imageTimer.stop();
                timeExpiredAction.run();
            }
        });
        JButton menuButton = createImageButton(
                "Pause Button.png",
                "Pause",
                52,
                24,
                null,
                () -> showGameMenu(returnToMenu, returnToLevels, restartAction));
        menuButton.setToolTipText("Pause");
        JLabel gameTitle = new JLabel("ASCEND", SwingConstants.CENTER);
        gameTitle.setForeground(new Color(211, 235, 239));
        gameTitle.setFont(gameTitle.getFont().deriveFont(Font.BOLD, 18f));
        progressLabel.setForeground(new Color(211, 235, 239));
        progressLabel.setFont(progressLabel.getFont().deriveFont(Font.BOLD, 14f));
        triesLabel.setForeground(new Color(211, 235, 239));

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.add(menuButton, BorderLayout.WEST);
        headerPanel.add(gameTitle, BorderLayout.CENTER);
        headerPanel.add(progressLabel, BorderLayout.EAST);

        imageLabel.setPreferredSize(new Dimension(660, 280));
        imageLabel.setBorder(BorderFactory.createEmptyBorder(30, 42, 54, 42));
        imageLabel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                refreshImageDisplay();
            }
        });
        JPanel mediaFrame = new ImageBackgroundPanel(
                GLASSES_BACKGROUND,
                new BorderLayout());
        mediaFrame.setPreferredSize(new Dimension(700, 310));
        mediaFrame.setMaximumSize(mediaFrame.getPreferredSize());
        mediaFrame.add(imageLabel, BorderLayout.CENTER);

        hintText.setLineWrap(true);
        hintText.setWrapStyleWord(true);
        hintText.setEditable(false);
        hintText.setFocusable(false);
        hintText.setOpaque(false);
        hintText.setForeground(new Color(226, 239, 242));
        hintText.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        JScrollPane descriptionScroll = createTextScrollPane(hintText);
        JPanel descriptionFrame = new ImageBackgroundPanel(
                loadUiImage("Frames", "Description Frame.png", "Description frame error"),
                new BorderLayout());
        descriptionFrame.setBorder(BorderFactory.createEmptyBorder(42, 18, 18, 18));
        descriptionFrame.add(descriptionScroll, BorderLayout.CENTER);
        descriptionFrame.setPreferredSize(new Dimension(230, 310));
        descriptionFrame.setVisible(false);

        JButton imageDescriptionButton = createImageButton(
                "Dropdown Description Button.png",
                "Show description",
                180,
                50,
                null,
                () -> { });
        if (imageDescriptionButton != null) {
            imageDescriptionButton.addActionListener(event -> {
                boolean showDescription = !descriptionFrame.isVisible();
                descriptionFrame.setVisible(showDescription);
                imageDescriptionButtonText(imageDescriptionButton, showDescription);
                gameScreen.revalidate();
                gameScreen.repaint();
            });
        }
        JPanel descriptionPanel = new JPanel(new BorderLayout(0, 6));
        descriptionPanel.setOpaque(false);
        if (imageDescriptionButton != null) {
            descriptionPanel.add(imageDescriptionButton, BorderLayout.NORTH);
        }
        descriptionPanel.add(descriptionFrame, BorderLayout.CENTER);
        descriptionPanel.add(triesLabel, BorderLayout.SOUTH);

        JPanel playArea = new JPanel(new GridBagLayout());
        playArea.setOpaque(false);

        timerLabel.setForeground(new Color(201, 238, 221));
        timerLabel.setFont(timerLabel.getFont().deriveFont(Font.BOLD, 18f));
        timerLabel.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        JPanel mediaColumn = new JPanel();
        mediaColumn.setLayout(new BoxLayout(mediaColumn, BoxLayout.Y_AXIS));
        mediaColumn.setOpaque(false);
        mediaColumn.add(Box.createVerticalGlue());
        mediaColumn.add(mediaFrame);
        mediaFrame.setAlignmentX(Component.CENTER_ALIGNMENT);
        timerLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        mediaColumn.add(timerLabel);
        mediaColumn.add(Box.createVerticalGlue());

        GridBagConstraints mediaConstraints = new GridBagConstraints();
        mediaConstraints.gridx = 0;
        mediaConstraints.gridy = 0;
        mediaConstraints.weightx = 0.74;
        mediaConstraints.weighty = 1;
        mediaConstraints.fill = GridBagConstraints.HORIZONTAL;
        mediaConstraints.anchor = GridBagConstraints.CENTER;
        mediaConstraints.insets = new Insets(0, 0, 0, 10);
        playArea.add(mediaColumn, mediaConstraints);

        GridBagConstraints descriptionConstraints = new GridBagConstraints();
        descriptionConstraints.gridx = 1;
        descriptionConstraints.gridy = 0;
        descriptionConstraints.weightx = 0.26;
        descriptionConstraints.weighty = 1;
        descriptionConstraints.fill = GridBagConstraints.VERTICAL;
        descriptionConstraints.anchor = GridBagConstraints.NORTH;
        descriptionConstraints.insets = new Insets(16, 8, 0, 0);
        playArea.add(descriptionPanel, descriptionConstraints);
        gameScreen.add(headerPanel, BorderLayout.NORTH);
        gameScreen.add(playArea, BorderLayout.CENTER);

        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "openGameMenu");
        frame.getRootPane().getActionMap().put("openGameMenu", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                menuButton.doClick();
            }
        });

        revealImageButton.addActionListener(event -> {
            int remaining = useImageReveal.getAsInt();
            if (remaining >= this.imageRevealsRemaining) {
                return;
            }
            this.imageRevealsRemaining = remaining;
            currentImageRevealed = true;
            currentImage = originalImage;
            currentBlurPasses = 0;
            refreshImageDisplay();
            updateRevealImageButton();
        });
        updateRevealImageButton();
        revealImageButton.setText("HINT  (" + imageRevealsRemaining + ")");
        revealImageButton.setFont(revealImageButton.getFont().deriveFont(Font.BOLD, 14f));
        revealImageButton.setForeground(new Color(214, 242, 245));
        revealImageButton.setBackground(new Color(13, 30, 39));
        revealImageButton.setFocusPainted(false);

        JButton disapproveButton = new JButton("Reject");
        styleDecisionButton(disapproveButton, new Color(192, 101, 111));
        disapproveButton.addActionListener(event -> {
            imageTimer.stop();
            disapproveAction.run();
        });
        JButton approveButton = new JButton("Accept");
        styleDecisionButton(approveButton, new Color(87, 181, 154));
        approveButton.addActionListener(event -> {
            imageTimer.stop();
            approveAction.run();
        });
        JPanel decisionButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        decisionButtons.setOpaque(false);
        decisionButtons.add(approveButton);
        decisionButtons.add(disapproveButton);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JPanel hintTab = new ImageBackgroundPanel(
                TAB_BACKGROUND,
                new FlowLayout(FlowLayout.LEFT, 18, 12));
        hintTab.setPreferredSize(new Dimension(180, 62));
        hintTab.add(revealImageButton);
        footer.add(hintTab, BorderLayout.WEST);
        footer.add(decisionButtons, BorderLayout.EAST);
        gameScreen.add(footer, BorderLayout.SOUTH);

        frame.setContentPane(gameScreen);
        frame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(frame);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private static void imageDescriptionButtonText(JButton button, boolean expanded) {
        button.setToolTipText(expanded ? "Hide description" : "Show description");
        button.getAccessibleContext().setAccessibleName(
                expanded ? "Hide description" : "Show description");
    }

    private static void styleDecisionButton(JButton button, Color color) {
        button.setFont(button.getFont().deriveFont(Font.BOLD, 17f));
        button.setForeground(new Color(10, 25, 32));
        button.setBackground(color);
        button.setFocusPainted(false);
        button.setPreferredSize(new Dimension(150, 48));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void showGameMenu(
            Runnable returnToMenu,
            Runnable returnToLevels,
            Runnable restartAction) {
        showGameMenu(
                frame,
                imageTimer,
                () -> imageTimer.start(),
                returnToMenu,
                returnToLevels,
                restartAction);
    }

    private static void showGameMenu(
            JFrame owner,
            Timer gameTimer,
            Runnable resumeAction,
            Runnable returnToMenu,
            Runnable returnToLevels,
            Runnable restartAction) {
        gameTimer.stop();
        JDialog gameMenu = new JDialog(owner, "Game Menu", true);
        gameMenu.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel options = new ImageBackgroundPanel(
                loadUiImage("Game", "Mini Menu BG.png", "Mini menu background error"),
                new GridBagLayout());
        options.setLayout(new BoxLayout(options, BoxLayout.Y_AXIS));
        options.setBorder(BorderFactory.createEmptyBorder(88, 38, 36, 38));

        JButton resumeButton = createImageButton(
                "Resume Button.png",
                "Resume",
                250,
                44,
                null,
                () -> {
                    gameMenu.dispose();
                    resumeAction.run();
                });
        JButton mainMenuButton = createImageButton(
                "Main Menu Button.png",
                "Main Menu",
                250,
                44,
                null,
                () -> {
                    gameMenu.dispose();
                    owner.dispose();
                    returnToMenu.run();
                });
        JButton levelsButton = createImageButton(
                "Archive.png",
                "Archive",
                250,
                44,
                null,
                () -> {
                    gameMenu.dispose();
                    owner.dispose();
                    returnToLevels.run();
                });
        JButton restartButton = createImageButton(
                "Restart Button.png",
                "Restart",
                250,
                44,
                null,
                () -> {
                    int choice = JOptionPane.showConfirmDialog(
                            gameMenu,
                            "Restart this play from the beginning? In-progress answers and score will be "
                                    + "discarded. Saved progress will remain.",
                            "Restart Play",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.QUESTION_MESSAGE);
                    if (choice == JOptionPane.YES_OPTION) {
                        gameMenu.dispose();
                        owner.dispose();
                        restartAction.run();
                    }
                });

        addMenuButton(options, resumeButton, 8);
        addMenuButton(options, mainMenuButton, 8);
        addMenuButton(options, levelsButton, 8);
        addMenuButton(options, restartButton, 8);

        gameMenu.setContentPane(options);
        gameMenu.setSize(350, 380);
        gameMenu.setResizable(false);
        gameMenu.setLocationRelativeTo(owner);
        gameMenu.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                if (owner.isDisplayable()) {
                    resumeAction.run();
                }
            }
        });
        gameMenu.setVisible(true);
    }

    public static void showMusicGuessingLevel(
            File musicFile,
            int levelIndex,
            int levelCount,
            Runnable returnToMenu,
            Runnable returnToLevels) {
        if (!musicFile.isFile()) {
            showError(
                    "The selected music level could not be found: "
                            + musicFile.getAbsolutePath(),
                    "Music level error");
            returnToLevels.run();
            return;
        }
        showMusicLevel(
                musicFile,
                levelIndex + 1,
                levelCount,
                returnToMenu,
                returnToLevels,
                levelIndex,
                null,
                true);
    }

    public static void autoplayMusicLevel(
            File musicFile,
            int levelIndex,
            int levelCount,
            Consumer<Boolean> scoreAction,
            Runnable returnToMenu,
            Runnable continueAction,
            boolean lastLevel) {
        if (!musicFile.isFile()) {
            showError(
                    "The selected music level could not be found: "
                            + musicFile.getAbsolutePath(),
                    "Music level error");
            continueAction.run();
            return;
        }
        showMusicLevel(
                musicFile,
                levelIndex + 1,
                levelCount,
                returnToMenu,
                continueAction,
                levelIndex,
                scoreAction,
                lastLevel);
    }

    private static void showMusicLevel(
            File musicFile,
            int levelNumber,
            int levelCount,
            Runnable returnToMenu,
            Runnable returnToLevels,
            int campaignIndex,
            Consumer<Boolean> autoplayScoreAction,
            boolean lastLevel) {

        JFrame musicFrame = getGameFrame();
        clearEndSequenceKeyBinding(musicFrame);

        Color background = new Color(18, 24, 32);
        Color accent = new Color(33, 190, 170);
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBackground(background);
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JLabel instructions = new JLabel(
                "Listen and decide whether to accept or reject.",
                SwingConstants.CENTER);
        instructions.setFont(instructions.getFont().deriveFont(Font.BOLD, 22f));
        instructions.setForeground(Color.WHITE);

        JLabel progressLabel = new JLabel(
                "Level " + levelNumber + " of " + levelCount,
                SwingConstants.CENTER);
        JLabel triesLabel = new JLabel("Tries: 1", SwingConstants.CENTER);
        JLabel timerLabel = new JLabel("Time: 30s", SwingConstants.CENTER);
        timerLabel.setForeground(Color.WHITE);
        JLabel status = new JLabel("Listen to the first hint.", SwingConstants.CENTER);
        status.setForeground(Color.LIGHT_GRAY);
        status.setFont(status.getFont().deriveFont(16f));

        JButton menuButton = new JButton("Menu");
        JButton toggleHintButton = new JButton("Show Hint");
        JButton playButton = new JButton("Play 2-second hint");
        playButton.setFont(playButton.getFont().deriveFont(Font.BOLD, 16f));
        playButton.setBackground(accent);
        playButton.setForeground(Color.BLACK);
        playButton.setFocusPainted(false);
        JButton skipButton = new JButton("Skip to 5-second hint");
        skipButton.setFont(skipButton.getFont().deriveFont(Font.BOLD, 16f));
        JButton approveButton = new JButton("Accept");
        JButton disapproveButton = new JButton("Reject");
        JProgressBar musicProgressBar = new JProgressBar(0, 1000);
        musicProgressBar.setStringPainted(true);
        musicProgressBar.setForeground(accent);
        musicProgressBar.setValue(0);
        musicProgressBar.setString(formatMusicTime(0) + " / " + formatMusicTime(2));
        JTextArea hintText = new JTextArea(Gameloop.getDescription(musicFile));
        hintText.setLineWrap(true);
        hintText.setWrapStyleWord(true);
        hintText.setEditable(false);
        hintText.setFocusable(false);
        hintText.setOpaque(false);
        hintText.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel hintPanel = new JPanel(new BorderLayout());
        hintPanel.setBorder(BorderFactory.createTitledBorder("Hint"));
        hintPanel.setPreferredSize(new Dimension(240, 560));
        hintPanel.add(createTextScrollPane(hintText), BorderLayout.CENTER);
        hintPanel.setVisible(false);
        JPanel hintButtonContainer = new JPanel(new GridBagLayout());
        hintButtonContainer.setPreferredSize(new Dimension(110, 560));
        hintButtonContainer.add(toggleHintButton);
        JPanel rightPanel = new JPanel(new BorderLayout(8, 0));
        rightPanel.add(hintButtonContainer, BorderLayout.WEST);
        rightPanel.add(hintPanel, BorderLayout.CENTER);

        int[] hintIndex = {0};
        int[] secondsRemaining = {30};
        long[] playbackStartedAt = {0L};
        int[] activeClipLength = {0};
        boolean[] roundFinished = {false};
        boolean[] answered = {false};
        boolean[] answerCorrect = {false};
        Process[] playback = {null};
        Timer[] playbackTimer = {null};
        Timer[] roundTimer = {null};
        int[] clipLengths = {2, 5, 10};
        Runnable stopPlayback = () -> {
            if (playbackTimer[0] != null) {
                playbackTimer[0].stop();
                playbackTimer[0] = null;
            }
            if (playback[0] != null && playback[0].isAlive()) {
                playback[0].destroy();
            }
            playback[0] = null;
            playButton.setEnabled(true);
        };
        Consumer<String> finishRound = message -> {
            if (roundTimer[0] != null) {
                roundTimer[0].stop();
            }
            stopPlayback.run();
            playButton.setEnabled(false);
            skipButton.setEnabled(false);
            approveButton.setEnabled(false);
            disapproveButton.setEnabled(false);
            triesLabel.setText("Tries: 0");
            roundFinished[0] = true;
            if (campaignIndex >= 0) {
                Gameloop.recordCampaignAnswer(
                        musicFile,
                        campaignIndex,
                        answered[0],
                        answerCorrect[0]);
            }
            Boolean correctAnswer = Gameloop.getCorrectAnswer(musicFile);
            String resultMarker = !answered[0] || correctAnswer == null
                    ? "[[SKIPPED]]"
                    : answerCorrect[0]
                            ? "[[CORRECT]]"
                            : "[[WRONG]]";
            Runnable finishAction = returnToLevels;
            String finalButtonText = "Back to Levels";
            if (autoplayScoreAction != null) {
                boolean unansweredEndingReached = campaignIndex >= 0
                        && Gameloop.getCampaignUnansweredCount(
                                Gameloop.getCampaignLevels(
                                        Gameloop.getCampaignDirectory(musicFile))) >= 5;
                finishAction = () -> {
                    autoplayScoreAction.accept(answered[0] && answerCorrect[0]);
                    returnToLevels.run();
                };
                finalButtonText = lastLevel || unansweredEndingReached
                        ? "View Campaign Ending"
                        : "Continue to Next Level";
            }
            showEndSequence(
                    musicFrame,
                    java.util.Collections.singletonList(resultMarker + message),
                    null,
                    finishAction,
                    finalButtonText,
                    musicFile,
                    autoplayScoreAction != null);
        };
        Runnable playClue = () -> {
            if (secondsRemaining[0] <= 0) {
                return;
            }
            stopPlayback.run();
            String vlcExecutable = findVlcExecutable();
            if (vlcExecutable == null) {
                showError(
                        "VLC was not found. Install VLC Media Player to play the MP3 clue.",
                        "Audio playback unavailable");
                return;
            }

            int clipLength = clipLengths[hintIndex[0]];
            try {
                playback[0] = new ProcessBuilder(
                        vlcExecutable,
                        "--intf=dummy",
                        "--no-one-instance",
                        "--no-video",
                        "--play-and-exit",
                        "--start-time=0",
                        "--stop-time=" + clipLength,
                        musicFile.getAbsolutePath())
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
                Process activePlayback = playback[0];
                playbackStartedAt[0] = System.currentTimeMillis();
                activeClipLength[0] = clipLength;
                musicProgressBar.setValue(0);
                musicProgressBar.setString(
                        formatMusicTime(0) + " / " + formatMusicTime(clipLength));
                playButton.setEnabled(false);
                status.setText("Playing the " + clipLength + "-second clue...");
                playbackTimer[0] = new Timer(100, event -> {
                    long elapsedMilliseconds = System.currentTimeMillis() - playbackStartedAt[0];
                    long clipDurationMilliseconds = activeClipLength[0] * 1000L;
                    int progress = elapsedMilliseconds >= clipDurationMilliseconds
                            ? 1000
                            : (int) (elapsedMilliseconds * 1000 / clipDurationMilliseconds);
                    int elapsedSeconds = (int) Math.min(
                            activeClipLength[0],
                            elapsedMilliseconds / 1000);
                    musicProgressBar.setValue(progress);
                    musicProgressBar.setString(formatMusicTime(elapsedSeconds)
                            + " / " + formatMusicTime(activeClipLength[0]));
                    if (elapsedMilliseconds >= clipDurationMilliseconds + 2000) {
                        stopPlayback.run();
                        musicProgressBar.setValue(1000);
                        if (musicFrame.isDisplayable() && secondsRemaining[0] > 0) {
                            status.setText(hintIndex[0] < clipLengths.length - 1
                                    ? "Hint finished. Decide or skip for a longer hint."
                                    : "Hint finished. Make your decision or replay it.");
                        }
                    }
                });
                playbackTimer[0].start();
                Thread playbackMonitor = new Thread(() -> {
                    try {
                        int exitCode = activePlayback.waitFor();
                        SwingUtilities.invokeLater(() -> {
                            if (playback[0] == activePlayback) {
                                stopPlayback.run();
                                if (exitCode != 0) {
                                    status.setText("VLC could not play the music clue.");
                                    showError(
                                            "VLC exited with code " + exitCode
                                                    + " while playing "
                                                    + musicFile.getName()
                                                    + ".",
                                            "Audio playback error");
                                } else {
                                    musicProgressBar.setValue(1000);
                                    musicProgressBar.setString(
                                            formatMusicTime(activeClipLength[0])
                                                    + " / "
                                                    + formatMusicTime(activeClipLength[0]));
                                    if (musicFrame.isDisplayable()
                                            && secondsRemaining[0] > 0) {
                                        status.setText(hintIndex[0] < clipLengths.length - 1
                                                ? "Hint finished. Decide or skip for a longer hint."
                                                : "Hint finished. Make your decision or replay it.");
                                    }
                                }
                            }
                        });
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                }, "ASCEND-audio-playback-monitor");
                playbackMonitor.setDaemon(true);
                playbackMonitor.start();
            } catch (IOException exception) {
                playback[0] = null;
                showError(
                        "Could not start VLC audio playback: " + exception.getMessage(),
                        "Audio playback error");
            }
        };
        Runnable approve = () -> {
            answered[0] = true;
            Boolean correctAnswer = Gameloop.getCorrectAnswer(musicFile);
            answerCorrect[0] = Boolean.TRUE.equals(correctAnswer);
            boolean correct = Boolean.TRUE.equals(correctAnswer);
            finishRound.accept(
                    "Music review complete.\n\n"
                    + "Your answer: Accept\n"
                    + "Correct answer: " + (correctAnswer == null
                            ? "Unknown" : (Boolean.TRUE.equals(correctAnswer) ? "Accept" : "Reject")) + "\n"
                    + "Result: " + (correct ? "Correct" : "Incorrect"));
        };
        Runnable disapprove = () -> {
            answered[0] = true;
            Boolean correctAnswer = Gameloop.getCorrectAnswer(musicFile);
            answerCorrect[0] = Boolean.FALSE.equals(correctAnswer);
            boolean correct = Boolean.FALSE.equals(correctAnswer);
            finishRound.accept(
                    "Music review complete.\n\n"
                    + "Your answer: Reject\n"
                    + "Correct answer: " + (correctAnswer == null
                            ? "Unknown" : (Boolean.TRUE.equals(correctAnswer) ? "Accept" : "Reject")) + "\n"
                    + "Result: " + (correct ? "Correct" : "Incorrect"));
        };
        playButton.addActionListener(event -> playClue.run());
        skipButton.addActionListener(event -> {
            if (hintIndex[0] < clipLengths.length - 1 && secondsRemaining[0] > 0) {
                hintIndex[0]++;
                playButton.setText("Play " + clipLengths[hintIndex[0]] + "-second hint");
                if (hintIndex[0] == clipLengths.length - 1) {
                    skipButton.setText("Longest hint reached");
                    skipButton.setEnabled(false);
                } else {
                    skipButton.setText("Skip to " + clipLengths[hintIndex[0] + 1]
                            + "-second hint");
                }
                playClue.run();
            }
        });
        approveButton.addActionListener(event -> {
            if (secondsRemaining[0] > 0) {
                approve.run();
            }
        });
        disapproveButton.addActionListener(event -> {
            if (secondsRemaining[0] > 0) {
                disapprove.run();
            }
        });
        menuButton.addActionListener(event -> {
            if (playback[0] != null) {
                stopPlayback.run();
                status.setText("Hint paused. Replay it after resuming.");
            }
            showGameMenu(
                    musicFrame,
                    roundTimer[0],
                    () -> {
                        if (!roundFinished[0] && secondsRemaining[0] > 0) {
                            roundTimer[0].start();
                        }
                    },
                    returnToMenu,
                    returnToLevels,
                    () -> showMusicLevel(
                            musicFile,
                            levelNumber,
                            levelCount,
                            returnToMenu,
                            returnToLevels,
                            campaignIndex,
                            autoplayScoreAction,
                            lastLevel));
        });
        toggleHintButton.addActionListener(event -> {
            boolean showHint = !hintPanel.isVisible();
            hintPanel.setVisible(showHint);
            toggleHintButton.setText(showHint ? "Hide Hint" : "Show Hint");
            musicFrame.revalidate();
            musicFrame.repaint();
        });
        musicFrame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                if (roundTimer[0] != null) {
                    roundTimer[0].stop();
                }
                stopPlayback.run();
            }
        });

        JPanel headerPanel = new JPanel(new BorderLayout());
        JPanel statusPanel = new JPanel(new GridLayout(2, 1));
        statusPanel.add(progressLabel);
        statusPanel.add(timerLabel);
        JPanel menuPanel = new JPanel(new GridLayout(2, 1, 0, 4));
        menuPanel.add(menuButton);
        menuPanel.add(triesLabel);
        headerPanel.add(menuPanel, BorderLayout.WEST);
        headerPanel.add(statusPanel, BorderLayout.CENTER);

        JLabel musicLabel = new JLabel("MUSIC CLUE", SwingConstants.CENTER);
        musicLabel.setForeground(accent);
        musicLabel.setFont(musicLabel.getFont().deriveFont(Font.BOLD, 36f));
        JPanel playerCenter = new JPanel(new GridLayout(2, 1, 0, 12));
        playerCenter.setBackground(Color.BLACK);
        playerCenter.add(musicLabel);
        playerCenter.add(instructions);
        JPanel playerControls = new JPanel(new BorderLayout(0, 8));
        playerControls.add(musicProgressBar, BorderLayout.NORTH);
        JPanel playbackButtons = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 8));
        playbackButtons.add(playButton);
        playbackButtons.add(skipButton);
        playerControls.add(playbackButtons, BorderLayout.CENTER);
        JPanel audioPanel = new JPanel(new BorderLayout(0, 16));
        audioPanel.setBackground(Color.BLACK);
        audioPanel.add(status, BorderLayout.NORTH);
        audioPanel.add(playerCenter, BorderLayout.CENTER);
        audioPanel.add(playerControls, BorderLayout.SOUTH);

        JPanel decisionPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 12));
        decisionPanel.add(approveButton);
        decisionPanel.add(disapproveButton);

        content.add(headerPanel, BorderLayout.NORTH);
        content.add(audioPanel, BorderLayout.CENTER);
        content.add(rightPanel, BorderLayout.EAST);
        content.add(decisionPanel, BorderLayout.SOUTH);
        musicFrame.setContentPane(content);
        musicFrame.setTitle("ASCEND - Music Guessing Level");
        musicFrame.setSize(1000, 650);
        lockWindowSize(musicFrame);
        musicFrame.setLocationRelativeTo(null);
        musicFrame.setVisible(true);
        roundTimer[0] = new Timer(1000, event -> {
            secondsRemaining[0]--;
            timerLabel.setText("Time: " + secondsRemaining[0] + "s");
            if (secondsRemaining[0] <= 0) {
                answered[0] = false;
                answerCorrect[0] = false;
                Boolean correctAnswer = Gameloop.getCorrectAnswer(musicFile);
                finishRound.accept(
                        "Time's up.\n\n"
                        + "No decision was made.\n"
                        + "Correct answer: " + (correctAnswer == null
                                ? "Unknown"
                                : (Boolean.TRUE.equals(correctAnswer) ? "Accept" : "Reject")));
            }
        });
        roundTimer[0].start();
    }

    private static String formatMusicTime(int seconds) {
        return String.format(
                java.util.Locale.ROOT,
                "%02d:%02d",
                seconds / 60,
                seconds % 60);
    }

    private static String findVlcExecutable() {
        String[] programFiles = {
            System.getenv("ProgramFiles"),
            System.getenv("ProgramFiles(x86)")
        };
        for (String directory : programFiles) {
            if (directory != null) {
                File executable = new File(
                        new File(new File(directory, "VideoLAN"), "VLC"),
                        "vlc.exe");
                if (executable.isFile()) {
                    return executable.getAbsolutePath();
                }
            }
        }

        String path = System.getenv("PATH");
        if (path != null) {
            for (String directory : path.split(
                    java.util.regex.Pattern.quote(File.pathSeparator))) {
                File executable = new File(directory, "vlc.exe");
                if (executable.isFile()) {
                    return executable.getAbsolutePath();
                }
            }
        }
        return null;
    }

    public static void launch(Runnable action) {
        SwingUtilities.invokeLater(action);
    }

    public static void showError(String message, String title) {
        JOptionPane.showMessageDialog(null, message, title, JOptionPane.ERROR_MESSAGE);
    }

    public static void showMessage(String message, String title) {
        JOptionPane.showMessageDialog(null, message, title, JOptionPane.INFORMATION_MESSAGE);
    }

    public static void showAutoplayEnding(
            int finaleIndex,
            int correctCount,
            int totalLevels,
            Runnable backAction) {
        TutorialPage[] pages = loadCharacterPages("finals.txt", "Finals");
        if (pages == null) {
            return;
        }

        String[] finaleNames = {
            "Perfect Finale",
            "All Incorrect Finale",
            "Imperfect Quiz Finale",
            "Unanswered Finale"
        };
        if (finaleIndex < 0 || finaleIndex >= finaleNames.length) {
            showError("The selected campaign ending is invalid.", "Ending error");
            return;
        }

        JFrame endingFrame = getGameFrame();
        clearEndSequenceKeyBinding(endingFrame);
        endingFrame.setTitle("ASCEND - " + finaleNames[finaleIndex]);

        Color background = new Color(18, 24, 32);
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(background);
        content.setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));
        JLabel progressLabel = new JLabel("", SwingConstants.CENTER);
        progressLabel.setForeground(Color.LIGHT_GRAY);
        JLabel title = new JLabel(
                finaleNames[finaleIndex].toUpperCase()
                        + (finaleIndex == 3
                                ? " - 5 or more images unanswered"
                                : " - Final score: " + correctCount + " / " + totalLevels),
                SwingConstants.CENTER);
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        JPanel header = new JPanel(new BorderLayout(0, 8));
        header.setOpaque(false);
        header.add(title, BorderLayout.NORTH);
        header.add(progressLabel, BorderLayout.SOUTH);

        CharacterDialoguePanel dialoguePanel = new CharacterDialoguePanel(background);
        dialoguePanel.setPreferredSize(new Dimension(0, 170));
        JPanel centerPanel = new JPanel(new BorderLayout());
        centerPanel.setOpaque(false);
        centerPanel.add(dialoguePanel, BorderLayout.SOUTH);

        JButton backButton = new JButton("Back to Levels");
        JButton continueButton = new JButton();
        continueButton.setFont(continueButton.getFont().deriveFont(Font.BOLD, 16f));
        continueButton.setBackground(new Color(33, 190, 170));
        continueButton.setForeground(Color.BLACK);
        continueButton.setFocusPainted(false);
        JPanel actions = new JPanel(new BorderLayout(12, 0));
        actions.setOpaque(false);
        actions.add(backButton, BorderLayout.WEST);
        actions.add(continueButton, BorderLayout.EAST);

        int[] currentPage = {0};
        Runnable showPage = () -> {
            dialoguePanel.showPage(pages[currentPage[0]]);
            progressLabel.setText(
                    "Finale " + (currentPage[0] + 1) + " of " + pages.length);
            continueButton.setText(
                    currentPage[0] == pages.length - 1
                            ? "Finish (Enter)"
                            : "Continue (Enter)");
        };
        backButton.addActionListener(event -> {
            dialoguePanel.stopTyping();
            endingFrame.dispose();
            backAction.run();
        });
        continueButton.addActionListener(event -> {
            if (dialoguePanel.finishTyping()) {
                return;
            }
            if (currentPage[0] == pages.length - 1) {
                dialoguePanel.stopTyping();
                endingFrame.dispose();
                backAction.run();
            } else {
                currentPage[0]++;
                showPage.run();
            }
        });
        endingFrame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ENTER"), "advanceFinale");
        endingFrame.getRootPane().getActionMap().put("advanceFinale",
                new AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        continueButton.doClick();
                    }
                });

        content.add(header, BorderLayout.NORTH);
        content.add(centerPanel, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        showPage.run();
        endingFrame.setContentPane(content);
        endingFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(endingFrame);
        endingFrame.setLocationRelativeTo(null);
        endingFrame.setVisible(true);
    }

    public static void showFinalLevel(String finaleName, Runnable backAction) {
        JFrame finalLevelFrame = new JFrame("ASCEND - " + finaleName);
        finalLevelFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(new Color(18, 24, 32));
        content.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        JLabel title = new JLabel(finaleName.toUpperCase(), SwingConstants.CENTER);
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 30f));

        JPanel videoPlaceholder = new JPanel(new GridBagLayout());
        videoPlaceholder.setBackground(Color.BLACK);
        JLabel placeholderLabel = new JLabel(
                "<html><div style='text-align:center'>MP4 VIDEO PLACEHOLDER<br>"
                + "Add the " + finaleName + " video here</div></html>",
                SwingConstants.CENTER);
        placeholderLabel.setForeground(Color.WHITE);
        placeholderLabel.setFont(placeholderLabel.getFont().deriveFont(Font.BOLD, 24f));
        videoPlaceholder.add(placeholderLabel);

        JButton backButton = new JButton("Back to Levels");
        backButton.addActionListener(event -> {
            finalLevelFrame.dispose();
            backAction.run();
        });

        content.add(title, BorderLayout.NORTH);
        content.add(videoPlaceholder, BorderLayout.CENTER);
        content.add(backButton, BorderLayout.SOUTH);
        finalLevelFrame.setContentPane(content);
        finalLevelFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(finalLevelFrame);
        finalLevelFrame.setLocationRelativeTo(null);
        finalLevelFrame.setVisible(true);
    }

    public boolean showImage(
            File file,
            int imageNumber,
            int totalImages,
            String hint,
            int triesRemaining,
            int revealStage,
            boolean blurImage) {
        try {
            BufferedImage image = ImageIO.read(file);
            if (image == null) {
                showError("Could not display " + file.getName() + ". It will be skipped.", "Image error");
                return false;
            }

            originalImage = image;
            currentImage = image;
            currentBlurPasses = blurImage
                    ? revealStage == 0 ? 3 : revealStage == 1 ? 1 : 0
                    : 0;
            currentImageRevealed = false;
            updateRevealImageButton();
            refreshImageDisplay();
            imageLabel.setText("");
            progressLabel.setText(imageNumber + " of " + totalImages + " — " + file.getName());
            triesLabel.setText("Tries: " + triesRemaining);
            hintText.setText(hint);
            secondsRemaining = TRY_TIME_SECONDS;
            timerLabel.setText("Time: " + secondsRemaining + "s");
            imageTimer.restart();
            return true;
        } catch (IOException exception) {
            showError(
                    "Could not read " + file.getName() + ": " + exception.getMessage(),
                    "Image error");
            return false;
        }
    }

    private void refreshImageDisplay() {
        if (currentImage == null) {
            return;
        }

        Insets insets = imageLabel.getInsets();
        int availableWidth = imageLabel.getWidth() - insets.left - insets.right;
        int availableHeight = imageLabel.getHeight() - insets.top - insets.bottom;
        if (availableWidth <= 0 || availableHeight <= 0) {
            return;
        }

        double scale = Math.min(
                availableWidth / (double) currentImage.getWidth(),
                availableHeight / (double) currentImage.getHeight());
        int displayWidth = Math.max(1, (int) (currentImage.getWidth() * scale));
        int displayHeight = Math.max(1, (int) (currentImage.getHeight() * scale));
        if (displayWidth == cachedDisplayWidth
                && displayHeight == cachedDisplayHeight
                && currentBlurPasses == cachedBlurPasses
                && currentImage == cachedSourceImage
                && cachedDisplayImage != null) {
            imageLabel.setIcon(new ImageIcon(cachedDisplayImage));
            return;
        }
        BufferedImage visibleImage = scaleImage(currentImage, displayWidth, displayHeight);
        for (int i = 0; i < currentBlurPasses; i++) {
            visibleImage = blur(visibleImage);
        }
        cachedDisplayImage = visibleImage;
        cachedSourceImage = currentImage;
        cachedDisplayWidth = displayWidth;
        cachedDisplayHeight = displayHeight;
        cachedBlurPasses = currentBlurPasses;
        imageLabel.setIcon(new ImageIcon(visibleImage));
    }

    private void updateRevealImageButton() {
        revealImageButton.setText("HINT  (" + imageRevealsRemaining + " left)");
        revealImageButton.setEnabled(
                imageRevealsRemaining > 0 && !currentImageRevealed && originalImage != null);
    }

    private static BufferedImage scaleImage(BufferedImage image, int width, int height) {
        BufferedImage scaledImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaledImage.createGraphics();
        graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, 0, 0, width, height, null);
        graphics.dispose();
        return scaledImage;
    }

    private static BufferedImage blur(BufferedImage image) {
        return BLUR_OPERATION.filter(image, null);
    }

    public void showResults(
            int correctCount,
            int scoredCount,
            int skippedCount,
            int unscoredCount,
            int campaignCorrectCount,
            int campaignSkippedCount,
            int campaignTotalLevels,
            java.util.List<String> endDescriptions,
            Runnable returnToLevels,
            String finalButtonText,
            boolean keepGameWindowOpen) {
        imageTimer.stop();
        java.util.List<String> resultPages = new java.util.ArrayList<>();
        resultPages.addAll(endDescriptions);
        if (resultPages.isEmpty()) {
            resultPages.add("[[SKIPPED]]No end-sequence media is available.");
        }
        String scoreSummary = (campaignTotalLevels > 0
                ? "Campaign correct answers: " + campaignCorrectCount
                        + " / " + campaignTotalLevels + "\n"
                : "Correct answers: " + correctCount + " / " + scoredCount + "\n")
                + "Skipped images: "
                + (campaignTotalLevels > 0
                        ? campaignSkippedCount + " / " + campaignTotalLevels
                        : skippedCount)
                + "\n"
                + "Images without an answer key: " + unscoredCount;

        showEndSequence(
                frame,
                resultPages,
                scoreSummary,
                returnToLevels,
                finalButtonText,
                null,
                keepGameWindowOpen);
    }

    private static void showEndSequence(
            JFrame resultFrame,
            java.util.List<String> resultPages,
            String scoreSummary,
            Runnable returnToLevels,
            String finalButtonText,
            File fullMusicTrack,
            boolean keepGameWindowOpen) {
        Process[] fullTrackPlayback = {null};
        Runnable stopFullTrack = () -> {
            if (fullTrackPlayback[0] != null && fullTrackPlayback[0].isAlive()) {
                fullTrackPlayback[0].destroy();
            }
            fullTrackPlayback[0] = null;
        };

        int totalSteps = Math.max(1, resultPages.size());
        int[] currentStep = {0};
        String extractedScoreSummary = scoreSummary;
        if (extractedScoreSummary == null) {
            String summary = resultPages.isEmpty() ? "" : resultPages.get(0);
            if (summary.startsWith("[[CORRECT]]")) {
                summary = summary.substring("[[CORRECT]]".length());
            } else if (summary.startsWith("[[WRONG]]")) {
                summary = summary.substring("[[WRONG]]".length());
            } else if (summary.startsWith("[[SKIPPED]]")) {
                summary = summary.substring("[[SKIPPED]]".length());
            }
            int scoreStart = summary.indexOf("\n\n");
            extractedScoreSummary = scoreStart < 0
                    ? ""
                    : summary.substring(scoreStart + 2).trim();
        }
        final String scoreSummaryForDisplay = extractedScoreSummary;

        JLabel sequenceLabel = new JLabel("", SwingConstants.CENTER);
        sequenceLabel.setForeground(new Color(195, 234, 241));
        sequenceLabel.setFont(sequenceLabel.getFont().deriveFont(Font.BOLD, 16f));

        JLabel notesTitle = new JLabel("NOTES");
        notesTitle.setForeground(Color.WHITE);
        notesTitle.setFont(notesTitle.getFont().deriveFont(Font.BOLD, 22f));
        JTextArea notesText = new JTextArea();
        notesText.setFont(notesText.getFont().deriveFont(17f));
        notesText.setLineWrap(true);
        notesText.setWrapStyleWord(true);
        notesText.setEditable(false);
        notesText.setFocusable(false);
        notesText.setOpaque(false);
        notesText.setForeground(Color.WHITE);
        notesText.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));

        JLabel scoreTitle = new JLabel("SCORE");
        scoreTitle.setForeground(Color.WHITE);
        scoreTitle.setFont(scoreTitle.getFont().deriveFont(Font.BOLD, 20f));
        JTextArea scoreText = new JTextArea(scoreSummaryForDisplay);
        scoreText.setFont(scoreText.getFont().deriveFont(14f));
        scoreText.setLineWrap(true);
        scoreText.setWrapStyleWord(true);
        scoreText.setEditable(false);
        scoreText.setFocusable(false);
        scoreText.setOpaque(false);
        scoreText.setForeground(Color.WHITE);

        JPanel scorePanel = new JPanel(new BorderLayout(0, 2));
        scorePanel.setOpaque(false);
        scorePanel.add(scoreTitle, BorderLayout.NORTH);
        scorePanel.add(createTextScrollPane(scoreText), BorderLayout.CENTER);

        JPanel notesPanel = new ImageBackgroundPanel(
                loadUiImage("Frames", "Media Notes Frame.png", "End sequence frame error"),
                new BorderLayout(0, 6));
        notesPanel.setBorder(BorderFactory.createEmptyBorder(32, 42, 26, 42));
        notesPanel.add(notesTitle, BorderLayout.NORTH);
        notesPanel.add(createTextScrollPane(notesText), BorderLayout.CENTER);
        notesPanel.add(scorePanel, BorderLayout.SOUTH);

        JLabel mediaTitle = new JLabel("MEDIA", SwingConstants.CENTER);
        mediaTitle.setForeground(Color.WHITE);
        mediaTitle.setFont(mediaTitle.getFont().deriveFont(Font.BOLD, 22f));
        JPanel mediaPanel = new ImageBackgroundPanel(
                loadUiImage("Frames", "Media Frame.png", "End sequence frame error"),
                new BorderLayout(0, 8));
        mediaPanel.setBorder(BorderFactory.createEmptyBorder(38, 28, 28, 28));
        mediaPanel.add(mediaTitle, BorderLayout.NORTH);

        JPanel pagePanel = new JPanel(new GridBagLayout());
        pagePanel.setOpaque(false);
        GridBagConstraints notesConstraints = new GridBagConstraints();
        notesConstraints.gridx = 0;
        notesConstraints.gridy = 0;
        notesConstraints.weightx = 0.68;
        notesConstraints.weighty = 1;
        notesConstraints.fill = GridBagConstraints.BOTH;
        notesConstraints.insets = new Insets(0, 0, 0, 6);
        pagePanel.add(notesPanel, notesConstraints);
        GridBagConstraints mediaConstraints = new GridBagConstraints();
        mediaConstraints.gridx = 1;
        mediaConstraints.gridy = 0;
        mediaConstraints.weightx = 0.32;
        mediaConstraints.weighty = 1;
        mediaConstraints.fill = GridBagConstraints.BOTH;
        mediaConstraints.insets = new Insets(0, 6, 0, 0);
        pagePanel.add(mediaPanel, mediaConstraints);

        JButton menuButton = createImageButton(
                "Menu Button.png",
                "Back to Levels",
                170,
                50,
                null,
                () -> {
                    stopFullTrack.run();
                    if (!keepGameWindowOpen) {
                        resultFrame.dispose();
                    }
                    returnToLevels.run();
                });
        JButton continueButton = createImageButton(
                "Next.png",
                "Continue",
                170,
                50,
                null,
                () -> {
                    if (currentStep[0] == totalSteps - 1) {
                        stopFullTrack.run();
                        if (!keepGameWindowOpen) {
                            resultFrame.dispose();
                        }
                        returnToLevels.run();
                    } else {
                        currentStep[0]++;
                    }
                });

        JPanel actions = new JPanel(new BorderLayout(12, 0));
        actions.setOpaque(false);
        if (menuButton != null) {
            actions.add(menuButton, BorderLayout.WEST);
        }
        if (continueButton != null) {
            actions.add(continueButton, BorderLayout.EAST);
        }
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        footer.add(actions, BorderLayout.SOUTH);

        if (fullMusicTrack != null) {
            JButton playFullTrackButton = new JButton("Play Full Song");
            playFullTrackButton.setFont(playFullTrackButton.getFont().deriveFont(Font.BOLD, 16f));
            playFullTrackButton.setBackground(new Color(33, 190, 170));
            playFullTrackButton.setForeground(Color.BLACK);
            playFullTrackButton.setFocusPainted(false);
            playFullTrackButton.addActionListener(event -> {
                if (fullTrackPlayback[0] != null && fullTrackPlayback[0].isAlive()) {
                    stopFullTrack.run();
                    playFullTrackButton.setText("Play Full Song");
                    return;
                }

                String vlcExecutable = findVlcExecutable();
                if (vlcExecutable == null) {
                    showError(
                            "VLC was not found. Install VLC Media Player to play the full song.",
                            "Audio playback unavailable");
                    return;
                }

                try {
                    fullTrackPlayback[0] = new ProcessBuilder(
                            vlcExecutable,
                            "--intf=dummy",
                            "--no-one-instance",
                            "--no-video",
                            "--play-and-exit",
                            fullMusicTrack.getAbsolutePath())
                            .redirectErrorStream(true)
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .start();
                    Process activePlayback = fullTrackPlayback[0];
                    playFullTrackButton.setText("Stop Full Song");
                    Thread playbackMonitor = new Thread(() -> {
                        try {
                            int exitCode = activePlayback.waitFor();
                            SwingUtilities.invokeLater(() -> {
                                if (fullTrackPlayback[0] == activePlayback) {
                                    fullTrackPlayback[0] = null;
                                    playFullTrackButton.setText("Play Full Song");
                                    if (exitCode != 0) {
                                        showError(
                                                "VLC exited with code " + exitCode
                                                        + " while playing "
                                                        + fullMusicTrack.getName() + ".",
                                                "Audio playback error");
                                    }
                                }
                            });
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                        }
                    }, "ASCEND-full-song-playback-monitor");
                    playbackMonitor.setDaemon(true);
                    playbackMonitor.start();
                } catch (IOException exception) {
                    fullTrackPlayback[0] = null;
                    showError(
                            "Could not start VLC audio playback: " + exception.getMessage(),
                            "Audio playback error");
                }
            });
            footer.add(playFullTrackButton, BorderLayout.NORTH);
            resultFrame.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    stopFullTrack.run();
                }
            });
        }

        ImageBackgroundPanel sequencePanel = new ImageBackgroundPanel(
                GAME_BACKGROUND,
                new BorderLayout(0, 8));
        sequencePanel.setBorder(BorderFactory.createEmptyBorder(18, 24, 20, 24));
        ImageBackgroundPanel framedContent = new ImageBackgroundPanel(
                loadUiImage("Frames", "Archives Frame.png", "End sequence frame error"),
                new BorderLayout(0, 8));
        framedContent.setBorder(BorderFactory.createEmptyBorder(28, 34, 24, 34));
        framedContent.add(pagePanel, BorderLayout.CENTER);
        framedContent.add(footer, BorderLayout.SOUTH);
        sequencePanel.add(sequenceLabel, BorderLayout.NORTH);
        sequencePanel.add(framedContent, BorderLayout.CENTER);

        Runnable showStep = () -> {
            String page = resultPages.isEmpty() ? "" : resultPages.get(currentStep[0]);
            BufferedImage stepBackground = GAME_BACKGROUND;
            if (page.startsWith("[[CORRECT]]")) {
                stepBackground = CORRECT_BACKGROUND;
                page = page.substring("[[CORRECT]]".length());
            } else if (page.startsWith("[[WRONG]]")) {
                stepBackground = WRONG_BACKGROUND;
                page = page.substring("[[WRONG]]".length());
            } else if (page.startsWith("[[SKIPPED]]")) {
                page = page.substring("[[SKIPPED]]".length());
            }

            String note = page;
            mediaPanel.removeAll();
            mediaPanel.add(mediaTitle, BorderLayout.NORTH);
            if (page.startsWith("[[REVEAL]]")) {
                String reveal = page.substring("[[REVEAL]]".length());
                int descriptionStart = reveal.indexOf('\n');
                String imagePath = descriptionStart < 0
                        ? reveal
                        : reveal.substring(0, descriptionStart);
                String description = descriptionStart < 0
                        ? ""
                        : reveal.substring(descriptionStart + 1).trim();
                note = description;
                File imageFile = new File(imagePath);
                try {
                    BufferedImage image = ImageIO.read(imageFile);
                    if (image == null) {
                        throw new IOException("Unsupported image format.");
                    }
                    double scale = Math.min(
                            220.0 / image.getWidth(),
                            180.0 / image.getHeight());
                    int width = Math.max(1, (int) (image.getWidth() * scale));
                    int height = Math.max(1, (int) (image.getHeight() * scale));
                    JLabel imagePage = new JLabel(
                            new ImageIcon(scaleImage(image, width, height)),
                            SwingConstants.CENTER);
                    imagePage.setText(imageFile.getName());
                    imagePage.setHorizontalTextPosition(SwingConstants.CENTER);
                    imagePage.setVerticalTextPosition(SwingConstants.BOTTOM);
                    imagePage.setForeground(Color.WHITE);
                    mediaPanel.add(imagePage, BorderLayout.CENTER);
                } catch (IOException exception) {
                    showError(
                            "Could not read " + imageFile.getAbsolutePath() + ": "
                                    + exception.getMessage(),
                            "End sequence image error");
                    JLabel imageError = new JLabel(
                            "Could not load " + imageFile.getName(),
                            SwingConstants.CENTER);
                    imageError.setForeground(Color.WHITE);
                    mediaPanel.add(imageError, BorderLayout.CENTER);
                }
            }
            if (fullMusicTrack != null) {
                note = Gameloop.getEndDescription(fullMusicTrack);
                JLabel audioMedia = new JLabel(
                        "<html><div style='text-align:center'>AUDIO TRACK<br>"
                                + fullMusicTrack.getName() + "</div></html>",
                        SwingConstants.CENTER);
                audioMedia.setForeground(Color.WHITE);
                mediaPanel.add(audioMedia, BorderLayout.CENTER);
            }

            notesText.setText(note);
            scoreText.setText(scoreSummaryForDisplay);
            sequencePanel.setBackgroundImage(stepBackground);
            sequenceLabel.setText(
                    "END SEQUENCE  " + (currentStep[0] + 1) + " / " + totalSteps);
            String accessibleAction = currentStep[0] == totalSteps - 1
                    ? finalButtonText
                    : "Continue";
            continueButton.setToolTipText(accessibleAction);
            continueButton.getAccessibleContext().setAccessibleName(accessibleAction);
            mediaPanel.revalidate();
            mediaPanel.repaint();
            pagePanel.revalidate();
            pagePanel.repaint();
        };
        continueButton.addActionListener(event -> showStep.run());
        menuButton.setToolTipText("Back to Levels");
        resultFrame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ENTER"), "advanceEndSequence");
        resultFrame.getRootPane().getActionMap().put("advanceEndSequence",
                new AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        continueButton.doClick();
                    }
                });

        showStep.run();
        resultFrame.setTitle("ASCEND - Results");
        resultFrame.setContentPane(sequencePanel);
        resultFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(resultFrame);
        resultFrame.setLocationRelativeTo(null);
        resultFrame.revalidate();
        resultFrame.repaint();
    }
}
