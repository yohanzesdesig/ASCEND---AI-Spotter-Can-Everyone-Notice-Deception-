package ASCEND;

import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.awt.image.*;
import java.awt.event.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.*;
import java.util.function.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.text.DefaultCaret;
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
    private static final BufferedImage DIALOGUE_TAB_BACKGROUND = loadUiImage(
            "Game",
            "Dialogue Tab BG.png",
            "Dialogue tab background error");
    private static final BufferedImage CHARACTER_DIALOGUE_FRAME = loadUiImage(
            "Frames",
            "Character Dialogue Frame.png",
            "Character dialogue frame error");
    private static final BufferedImage CHARACTER_PROFILE_FRAME = loadUiImage(
            "Frames",
            "Character Profile Frame.png",
            "Character profile frame error");
    private static final BufferedImage CHARACTER_NAME_FRAME = loadUiImage(
            "Frames",
            "Character Name Frame.png",
            "Character name frame error");
    private static final BufferedImage ARCHIVES_FRAME = loadUiImage(
            "Frames",
            "Archives Frame.png",
            "Archives frame error");
    private static final BufferedImage SCORE_FRAME = loadUiImage(
            "Frames",
            "Score Frame.png",
            "Score frame error");
    private static final BufferedImage LEVEL_PREVIEW_FRAME = loadUiImage(
            "Frames",
            "Level Preview.png",
            "Level preview frame error");
    private static final BufferedImage LEVEL_BUTTON_FRAME = loadUiImage(
            "Frames",
            "Level Button.png",
            "Level button frame error");
    private static final BufferedImage MEDIA_FRAME = loadUiImage(
            "Frames",
            "Media Frame.png",
            "Media frame error");
    private static final BufferedImage MUTE_BUTTON_IMAGE = loadUiImage(
            "Buttons",
            "Mute Button.png",
            "Mute button error");
    private static final int WINDOW_WIDTH = 1000;
    private static final int WINDOW_HEIGHT = 650;
    private static final double MENU_BUTTON_SCALE = 0.7;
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
    private static final File BGM_DIRECTORY = new File(
            new File(new File(ASSETS_DIRECTORY, "UI"), "Sfx"), "BGM");
    private static final BackgroundMusic BACKGROUND_MUSIC = new BackgroundMusic();
    private static final Set<Process> AUDIO_PROCESSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final List<JButton> muteButtons = new ArrayList<>();
    private static JFrame gameFrame;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Process[] processes;
            synchronized (AUDIO_PROCESSES) {
                processes = AUDIO_PROCESSES.toArray(new Process[0]);
            }
            for (Process process : processes) {
                process.destroyForcibly();
            }
            for (Process process : processes) {
                try {
                    process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }, "ASCEND-audio-shutdown"));
    }

    private static final class BackgroundMusic {
        private static final int DEFAULT_VOLUME = 256;
        private static final int MUSIC_LEVEL_VOLUME = 64;
        private Process player;
        private File currentTrack;
        private Socket controlSocket;
        private BufferedWriter controlWriter;
        private boolean muted;
        private boolean musicLevelActive;
        private boolean reportedMissingVlc;

        private synchronized boolean isMuted() {
            return muted;
        }

        private synchronized void toggleMute() {
            muted = !muted;
            updateVolume();
        }

        private synchronized void setMusicLevelActive(boolean active) {
            musicLevelActive = active;
            updateVolume();
        }

        private void updateVolume() {
            if (controlWriter != null) {
                try {
                    sendVolume();
                } catch (IOException exception) {
                    closeControlConnection();
                    showError(
                            "Could not update the background music volume: "
                                    + exception.getMessage(),
                            "Audio playback error");
                }
            }
        }

        private synchronized void play(File track) {
            if (player != null && player.isAlive()
                    && track.equals(currentTrack)) {
                return;
            }
            stop();
            if (!track.isFile()) {
                showError(
                        "The background music file could not be found: "
                                + track.getAbsolutePath(),
                        "Background music error");
                return;
            }

            String vlcExecutable = findVlcExecutable();
            if (vlcExecutable == null) {
                if (!reportedMissingVlc) {
                    reportedMissingVlc = true;
                    showError(
                            "VLC was not found. Install VLC Media Player to play background music.",
                            "Audio playback unavailable");
                }
                return;
            }

            try (ServerSocket portReservation = new ServerSocket(0)) {
                int controlPort = portReservation.getLocalPort();
                player = new ProcessBuilder(
                        vlcExecutable,
                        "--intf=dummy",
                        "--extraintf=rc",
                        "--rc-host=127.0.0.1:" + controlPort,
                        "--rc-quiet",
                        "--no-video",
                        "--loop",
                        "--volume=" + currentVolume(),
                        track.getAbsolutePath())
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
                AUDIO_PROCESSES.add(player);
                currentTrack = track;
                Process activePlayer = player;
                Thread controlConnector = new Thread(
                        () -> connectControl(activePlayer, controlPort),
                        "ASCEND-background-music-control");
                controlConnector.setDaemon(true);
                controlConnector.start();
                Thread playbackMonitor = new Thread(() -> monitorPlayback(activePlayer),
                        "ASCEND-background-music-monitor");
                playbackMonitor.setDaemon(true);
                playbackMonitor.start();
            } catch (IOException exception) {
                player = null;
                currentTrack = null;
                showError(
                        "Could not start background music "
                                + track.getName() + ": " + exception.getMessage(),
                        "Audio playback error");
            }
        }

        private void connectControl(Process activePlayer, int controlPort) {
            IOException lastError = null;
            for (int attempt = 0; attempt < 30 && activePlayer.isAlive(); attempt++) {
                Socket candidate = new Socket();
                try {
                    candidate.connect(
                            new InetSocketAddress("127.0.0.1", controlPort),
                            500);
                    BufferedWriter writer = new BufferedWriter(
                            new OutputStreamWriter(candidate.getOutputStream()));
                    synchronized (this) {
                        if (player != activePlayer) {
                            candidate.close();
                            return;
                        }
                        controlSocket = candidate;
                        controlWriter = writer;
                        sendVolume();
                    }
                    return;
                } catch (IOException exception) {
                    lastError = exception;
                    try {
                        candidate.close();
                    } catch (IOException closeException) {
                        exception.addSuppressed(closeException);
                    }
                }

                try {
                    Thread.sleep(100);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }

            synchronized (this) {
                if (player == activePlayer && activePlayer.isAlive()) {
                    stop();
                    String detail = lastError == null
                            ? "VLC did not accept a control connection."
                            : lastError.getMessage();
                    SwingUtilities.invokeLater(() -> showError(
                            "Could not connect to VLC to control background music: "
                                    + detail,
                            "Audio playback error"));
                }
            }
        }

        private void sendVolume() throws IOException {
            controlWriter.write("volume " + currentVolume());
            controlWriter.newLine();
            controlWriter.flush();
        }

        private int currentVolume() {
            if (muted) {
                return 0;
            }
            return musicLevelActive ? MUSIC_LEVEL_VOLUME : DEFAULT_VOLUME;
        }

        private void monitorPlayback(Process activePlayer) {
            try {
                int exitCode = activePlayer.waitFor();
                AUDIO_PROCESSES.remove(activePlayer);
                synchronized (this) {
                    if (player != activePlayer) {
                        return;
                    }
                    player = null;
                    currentTrack = null;
                    closeControlConnection();
                }
                if (exitCode != 0) {
                    SwingUtilities.invokeLater(() -> showError(
                            "VLC exited with code " + exitCode
                                    + " while playing background music.",
                            "Audio playback error"));
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }

        private synchronized void stop() {
            Process activePlayer = player;
            player = null;
            currentTrack = null;
            closeControlConnection();
            if (activePlayer != null && activePlayer.isAlive()) {
                activePlayer.destroy();
            }
        }

        private void closeControlConnection() {
            controlWriter = null;
            if (controlSocket != null) {
                try {
                    controlSocket.close();
                } catch (IOException exception) {
                    SwingUtilities.invokeLater(() -> showError(
                            "Could not close the VLC background music control connection: "
                                    + exception.getMessage(),
                            "Audio playback error"));
                }
                controlSocket = null;
            }
        }
    }

    private static void playBackgroundMusic(String fileName) {
        BACKGROUND_MUSIC.setMusicLevelActive(false);
        BACKGROUND_MUSIC.play(new File(BGM_DIRECTORY, fileName));
    }

    private static void playMusicLevelBackgroundMusic(String fileName) {
        BACKGROUND_MUSIC.setMusicLevelActive(true);
        BACKGROUND_MUSIC.play(new File(BGM_DIRECTORY, fileName));
    }

    private static JButton createMuteButton() {
        JButton button = new JButton();
        button.setFont(button.getFont().deriveFont(Font.BOLD, 12f));
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setMargin(new Insets(0, 0, 0, 0));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        updateMuteButton(button);
        for (Iterator<JButton> buttons = muteButtons.iterator(); buttons.hasNext();) {
            if (SwingUtilities.getWindowAncestor(buttons.next()) == null) {
                buttons.remove();
            }
        }
        muteButtons.add(button);
        button.addActionListener(event -> {
            BACKGROUND_MUSIC.toggleMute();
            for (Iterator<JButton> buttons = muteButtons.iterator(); buttons.hasNext();) {
                JButton muteButton = buttons.next();
                if (muteButton != button
                        && SwingUtilities.getWindowAncestor(muteButton) == null) {
                    buttons.remove();
                } else {
                    updateMuteButton(muteButton);
                }
            }
        });
        return button;
    }

    private static void updateMuteButton(JButton button) {
        boolean muted = BACKGROUND_MUSIC.isMuted();
        String actionName = muted ? "Unmute" : "Mute";
        button.setText("");
        button.setIcon(MUTE_BUTTON_IMAGE == null
                ? null
                : new ImageIcon(createMuteButtonImage(muted)));
        button.setPreferredSize(new Dimension(36, 36));
        button.setMinimumSize(button.getPreferredSize());
        button.setMaximumSize(button.getPreferredSize());
        button.setToolTipText(actionName + " background music");
        button.getAccessibleContext().setAccessibleName(actionName + " background music");
    }

    private static BufferedImage createMuteButtonImage(boolean muted) {
        BufferedImage icon = scaleImage(MUTE_BUTTON_IMAGE, 30, 30);
        if (!muted) {
            return icon;
        }

        Graphics2D graphics = icon.createGraphics();
        try {
            graphics.setColor(new Color(235, 90, 100));
            graphics.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.drawLine(5, 25, 25, 5);
        } finally {
            graphics.dispose();
        }
        return icon;
    }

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
    private final JLabel hintCountLabel = new JLabel("", SwingConstants.CENTER);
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

    private static final class MusicTrackMetadata {
        private final String title;
        private final String artist;
        private final String coverFileName;

        private MusicTrackMetadata(String title, String artist, String coverFileName) {
            this.title = title;
            this.artist = artist;
            this.coverFileName = coverFileName;
        }
    }

    private static MusicTrackMetadata loadMusicTrackMetadata(File musicFile) {
        File metadataFile = new File(new File(ASSETS_DIRECTORY, "Text"), "audio.txt");
        try {
            List<String> metadataLines = Files.readAllLines(
                    metadataFile.toPath(),
                    StandardCharsets.UTF_8);
            for (int lineIndex = 0; lineIndex < metadataLines.size(); lineIndex++) {
                String line = metadataLines.get(lineIndex).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }

                String[] fields = line.split("\\|", -1);
                if (fields.length != 4) {
                    throw new IOException(
                            "Expected four pipe-separated fields on line "
                                    + (lineIndex + 1) + " of " + metadataFile.getName() + ".");
                }
                if (fields[0].trim().equalsIgnoreCase(musicFile.getName())) {
                    String title = fields[1].trim();
                    String artist = fields[2].trim();
                    String coverFileName = fields[3].trim();
                    if (title.isEmpty() || artist.isEmpty() || coverFileName.isEmpty()) {
                        throw new IOException(
                                "The title, artist, and cover filename must all be filled in "
                                        + "for " + musicFile.getName() + ".");
                    }
                    return new MusicTrackMetadata(title, artist, coverFileName);
                }
            }
            throw new IOException(
                    "No metadata entry was found for " + musicFile.getName() + ".");
        } catch (IOException exception) {
            showError(
                    "Could not load music metadata from "
                            + metadataFile.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Music metadata error");
            return new MusicTrackMetadata(musicFile.getName(), "Artist not assigned", "");
        }
    }

    private static String loadImageTitle(File imageFile) {
        File metadataFile = new File(new File(ASSETS_DIRECTORY, "Text"), "pics.txt");
        try {
            List<String> metadataLines = Files.readAllLines(
                    metadataFile.toPath(),
                    StandardCharsets.UTF_8);
            for (int lineIndex = 0; lineIndex < metadataLines.size(); lineIndex++) {
                String line = metadataLines.get(lineIndex).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }

                String[] fields = line.split("\\|", -1);
                if (fields.length != 2) {
                    throw new IOException(
                            "Expected two pipe-separated fields on line "
                                    + (lineIndex + 1) + " of " + metadataFile.getName() + ".");
                }
                if (fields[0].trim().equalsIgnoreCase(imageFile.getName())) {
                    String title = fields[1].trim();
                    if (title.isEmpty()) {
                        throw new IOException(
                                "The image title must be filled in for "
                                        + imageFile.getName() + ".");
                    }
                    return title;
                }
            }
        } catch (IOException exception) {
            showError(
                    "Could not load image titles from "
                            + metadataFile.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Image title error");
        }
        return imageFile.getName();
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static BufferedImage loadMusicCover(String coverFileName) {
        File coverDirectory = new File(new File(ASSETS_DIRECTORY, "Audio"), "Cover");
        File coverFile = new File(coverDirectory, coverFileName);
        try {
            BufferedImage image = ImageIO.read(coverFile);
            if (image == null) {
                showError(
                        "The music cover could not be decoded: "
                                + coverFile.getAbsolutePath(),
                        "Music cover error");
            }
            return image;
        } catch (IOException exception) {
            showError(
                    "Could not load the music cover: "
                            + coverFile.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Music cover error");
            return null;
        }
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
        private static final long serialVersionUID = 1L;
        private transient BufferedImage backgroundImage;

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
        private static final long serialVersionUID = 1L;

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
        private final String imageName;
        private final String text;

        private TutorialPage(
                String characterKey,
                String characterName,
                String imageName,
                String text) {
            this.characterKey = characterKey;
            this.characterName = characterName;
            this.imageName = imageName;
            this.text = text;
        }
    }

    private static final class CharacterDialoguePanel extends JPanel {
        private static final long serialVersionUID = 1L;

        private final JTextArea dialogue = new JTextArea();
        private final JLabel characterLabel = new JLabel("", SwingConstants.CENTER);
        private final JLabel characterImage = new JLabel("", SwingConstants.CENTER);
        private final transient BufferedImage dialogueFrame;
        private Timer typingTimer;
        private String pageText = "";
        private int displayedCodePoints;
        private int totalCodePoints;

        private CharacterDialoguePanel(Color background) {
            this(background, false);
        }

        private CharacterDialoguePanel(Color background, boolean tutorial) {
            super(new BorderLayout(8, 0));
            setOpaque(true);
            setBackground(background);
            dialogueFrame = CHARACTER_DIALOGUE_FRAME;
            if (dialogueFrame != null) {
                setBorder(BorderFactory.createEmptyBorder(12, 8, 12, 12));
                setBackground(new Color(18, 24, 32, 0));
                setOpaque(false);
            }
            setLayout(new BorderLayout(8, 0));

            dialogue.setFont(dialogue.getFont().deriveFont(tutorial ? 14f : 16f));
            dialogue.setLineWrap(true);
            dialogue.setWrapStyleWord(true);
            dialogue.setEditable(false);
            dialogue.setFocusable(false);
            dialogue.setOpaque(false);
            dialogue.setForeground(Color.WHITE);
            dialogue.setBorder(tutorial
                    ? BorderFactory.createEmptyBorder(5, 8, 5, 8)
                    : BorderFactory.createEmptyBorder(8, 12, 8, 12));
            dialogue.setCaretPosition(0);
            dialogue.setCaretColor(background);
            ((DefaultCaret) dialogue.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

            characterLabel.setForeground(Color.WHITE);
            characterLabel.setFont(characterLabel.getFont().deriveFont(Font.BOLD, 17f));
            characterLabel.setHorizontalTextPosition(SwingConstants.CENTER);
            characterLabel.setVerticalTextPosition(SwingConstants.CENTER);
            characterLabel.setPreferredSize(new Dimension(120, 28));
            characterLabel.setMinimumSize(characterLabel.getPreferredSize());
            characterLabel.setMaximumSize(characterLabel.getPreferredSize());
            characterImage.setPreferredSize(tutorial
                    ? new Dimension(92, 92)
                    : new Dimension(118, 155));
            characterImage.setMinimumSize(characterImage.getPreferredSize());
            characterImage.setMaximumSize(characterImage.getPreferredSize());

            JPanel characterPanel = new JPanel();
            characterPanel.setOpaque(false);
            characterPanel.setLayout(new BoxLayout(characterPanel, BoxLayout.Y_AXIS));
            characterImage.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);
            characterLabel.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);
            characterPanel.add(characterImage);
            characterPanel.add(Box.createVerticalStrut(3));
            characterPanel.add(characterLabel);

            JPanel framedDialogue = new ImageBackgroundPanel(
                    dialogueFrame,
                    new BorderLayout());
            framedDialogue.setBorder(tutorial
                    ? BorderFactory.createEmptyBorder(6, 8, 6, 8)
                    : BorderFactory.createEmptyBorder(12, 14, 12, 14));
            framedDialogue.add(createTextScrollPane(dialogue), BorderLayout.CENTER);

            add(characterPanel, BorderLayout.WEST);
            add(framedDialogue, BorderLayout.CENTER);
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
            BufferedImage profileFrame = loadUiImage(
                    "Frames",
                    "Character Profile Frame.png",
                    "Character profile frame error");
            BufferedImage nameFrame = loadUiImage(
                    "Frames",
                    "Character Name Frame.png",
                    "Character name frame error");
            characterImage.setIcon(portrait == null && profileFrame == null
                    ? null
                    : new ImageIcon(createCharacterPortrait(portrait, profileFrame)));
            characterImage.setVisible(portrait != null || profileFrame != null);
            characterLabel.setIcon(nameFrame == null
                    ? null
                    : new ImageIcon(scaleImage(nameFrame, 120, 28)));
            characterLabel.setVisible(page.characterName != null);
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

    private static BufferedImage[] loadTutorialImages(TutorialPage[] pages) {
        File tutorialDirectory = new File(new File(ASSETS_DIRECTORY, "UI"), "Tutorial");
        BufferedImage[] images = new BufferedImage[pages.length];
        try {
            for (int i = 0; i < pages.length; i++) {
                if (pages[i].imageName == null || pages[i].imageName.trim().isEmpty()) {
                    showError(
                            "Tutorial dialogue " + (i + 1)
                                    + " needs an [image:filename] directive in "
                                    + "Assets/Text/Tutorial.txt.",
                            "Tutorial image error");
                    return null;
                }

                String imageName = pages[i].imageName.trim();
                File imageFile = new File(tutorialDirectory, imageName);
                if (!imageFile.getName().contains(".")) {
                    imageFile = new File(tutorialDirectory, imageName + ".jpg");
                }
                if (!imageFile.getCanonicalFile().getParentFile().equals(
                        tutorialDirectory.getCanonicalFile())) {
                    showError(
                            "Tutorial image names must refer to files inside "
                                    + tutorialDirectory.getAbsolutePath(),
                            "Tutorial image error");
                    return null;
                }
                if (!imageFile.isFile()) {
                    showError(
                            "The tutorial image could not be found: "
                                    + imageFile.getAbsolutePath(),
                            "Tutorial image error");
                    return null;
                }
                images[i] = ImageIO.read(imageFile);
                if (images[i] == null) {
                    showError(
                            "The tutorial image could not be decoded: "
                                    + imageFile.getAbsolutePath(),
                            "Tutorial image error");
                    return null;
                }
            }
        } catch (IOException exception) {
            showError(
                    "Could not read a tutorial image: "
                            + exception.getMessage(),
                    "Tutorial image error");
            return null;
        }
        return images;
    }

    private static TutorialPage[][] loadFinalPages(String fileName) {
        File finalsFile = new File(new File(ASSETS_DIRECTORY, "Text"), fileName);
        if (!finalsFile.isFile()) {
            showError(
                    "The Finals file could not be found: "
                            + finalsFile.getAbsolutePath(),
                    "Finals file error");
            return null;
        }

        try {
            String finalsText = String.join(
                    "\n",
                    Files.readAllLines(finalsFile.toPath(), StandardCharsets.UTF_8));
            String[] endings = finalsText.split("\\$", -1);
            if (endings.length != 4) {
                showError(
                        "The Finals file must contain exactly four endings separated by $.",
                        "Finals file error");
                return null;
            }

            TutorialPage[][] pagesByEnding = new TutorialPage[4][];
            for (int i = 0; i < endings.length; i++) {
                pagesByEnding[i] = Arrays.stream(endings[i].split("@"))
                        .map(String::trim)
                        .filter(page -> !page.isEmpty())
                        .map(UI::parseTutorialPage)
                        .toArray(TutorialPage[]::new);
                if (pagesByEnding[i].length == 0) {
                    showError(
                            "Finale " + (i + 1)
                                    + " in Finals.txt does not contain any pages.",
                            "Finals file error");
                    return null;
                }
            }
            return pagesByEnding;
        } catch (IOException exception) {
            showError(
                    "Could not read " + finalsFile.getAbsolutePath() + ": "
                            + exception.getMessage(),
                    "Finals file error");
            return null;
        }
    }

    private static TutorialPage parseTutorialPage(String page) {
        String characterKey = null;
        String characterName = null;
        String imageName = null;
        String text = page.trim();
        while (text.startsWith("[") && text.indexOf(']') >= 0) {
            int directiveEnd = text.indexOf(']');
            String directive = text.substring(1, directiveEnd).trim();
            if (directive.toLowerCase(Locale.ROOT).startsWith("character:")) {
                String value = directive.substring("character:".length()).trim();
                String[] parts = value.split("\\|", 2);
                characterKey = parts[0].trim();
                characterName = parts.length == 2
                        ? parts[1].trim()
                        : parts[0].trim();
            } else if (directive.toLowerCase(Locale.ROOT).startsWith("image:")) {
                imageName = directive.substring("image:".length()).trim();
            } else {
                break;
            }
            text = text.substring(directiveEnd + 1).trim();
        }
        return new TutorialPage(characterKey, characterName, imageName, text);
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

    private static BufferedImage createCharacterPortrait(
            BufferedImage portrait,
            BufferedImage profileFrame) {
        int width = 118;
        int height = 155;
        BufferedImage image = new BufferedImage(
                width,
                height,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (portrait != null) {
                BufferedImage scaledPortrait = scaleCharacterImage(
                        portrait,
                        87,
                        122);
                graphics.drawImage(
                        scaledPortrait,
                        (width - scaledPortrait.getWidth()) / 2,
                        (height - scaledPortrait.getHeight()) / 2 - 4,
                        null);
            }
            if (profileFrame != null) {
                graphics.drawImage(profileFrame, 0, 0, width, height, null);
            }
        } finally {
            graphics.dispose();
        }
        return image;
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

        int paddingX = Math.max(2, (right - left + 1) / 20);
        int paddingY = Math.max(2, (bottom - top + 1) / 20);
        left = Math.max(0, left - paddingX);
        top = Math.max(0, top - paddingY);
        right = Math.min(image.getWidth() - 1, right + paddingX);
        bottom = Math.min(image.getHeight() - 1, bottom + paddingY);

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
        playBackgroundMusic("Dialogue.mp3");
        TutorialPage[] pages = loadCharacterPages("tutorial.txt", "Tutorial");
        if (pages == null) {
            menuAction.run();
            return;
        }
        BufferedImage[] tutorialImages = loadTutorialImages(pages);
        if (tutorialImages == null) {
            menuAction.run();
            return;
        }

        JFrame tutorialFrame = new JFrame("ASCEND Tutorial");
        tutorialFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Color background = new Color(18, 24, 32);
        CharacterDialoguePanel dialoguePanel = new CharacterDialoguePanel(background, true);
        dialoguePanel.setPreferredSize(new Dimension(0, 135));

        JPanel centerPanel = new JPanel(new BorderLayout(0, 12));
        centerPanel.setOpaque(false);
        JLabel tutorialImage = new JLabel("", SwingConstants.CENTER);
        tutorialImage.setPreferredSize(new Dimension(900, 350));
        centerPanel.add(tutorialImage, BorderLayout.CENTER);

        JLabel progressLabel = new JLabel("", SwingConstants.CENTER);
        progressLabel.setForeground(Color.LIGHT_GRAY);
        JButton continueButton = createImageButton(
                "Next.png",
                "Next",
                170,
                56,
                null,
                () -> { });
        JButton menuButton = createImageButton(
                "Back.png",
                "Back to Menu",
                170,
                56,
                null,
                () -> { });
        JButton skipButton = createImageButton(
                "Skip Button.png",
                "Skip Tutorial",
                170,
                56,
                null,
                () -> { });
        if (continueButton == null || menuButton == null || skipButton == null) {
            menuAction.run();
            return;
        }
        JPanel dialogueTab = createDialogueTab(
                dialoguePanel,
                menuButton,
                skipButton,
                continueButton);
        dialogueTab.setPreferredSize(new Dimension(0, 235));

        JPanel content = new ImageBackgroundPanel(
                TAB_BACKGROUND,
                new BorderLayout(0, 12));
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(createMuteButton(), BorderLayout.WEST);
        header.add(progressLabel, BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);
        content.add(centerPanel, BorderLayout.CENTER);
        centerPanel.add(dialogueTab, BorderLayout.SOUTH);
        content.setBorder(BorderFactory.createEmptyBorder(20, 24, 24, 24));

        Runnable finishTutorial = () -> {
            dialoguePanel.stopTyping();
            tutorialFrame.dispose();
            startAction.run();
        };
        int[] currentPage = {0};
        Runnable updateTutorialImage = () -> {
            Dimension imageArea = tutorialImage.getSize();
            int maxWidth = imageArea.width > 0 ? imageArea.width : 900;
            int maxHeight = imageArea.height > 0 ? imageArea.height : 350;
            tutorialImage.setIcon(new ImageIcon(scaleImageToFit(
                    tutorialImages[currentPage[0]],
                    maxWidth,
                    maxHeight)));
        };
        tutorialImage.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                updateTutorialImage.run();
            }
        });
        Runnable showPage = () -> {
            dialoguePanel.showPage(pages[currentPage[0]]);
            updateTutorialImage.run();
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
        tutorialFrame.setContentPane(content);
        tutorialFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(tutorialFrame);
        tutorialFrame.setLocationRelativeTo(null);
        tutorialFrame.setVisible(true);
    }

    public static void showMenu(
            Runnable playAction,
            Runnable continueAction,
            boolean canContinue,
            Runnable chooseLevelAction,
            Runnable devModeAction,
            Runnable exitAction) {
        playBackgroundMusic("Main Menu.mp3");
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
        if (exitButton != null) {
            JPanel exitActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            exitActions.setOpaque(false);
            exitActions.add(exitButton);
            exitActions.add(createMuteButton());
            exitActions.setAlignmentX(Component.RIGHT_ALIGNMENT);
            if (buttonsPanel.getComponentCount() > 0) {
                buttonsPanel.add(Box.createVerticalStrut(8));
            }
            buttonsPanel.add(exitActions);
        }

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

    private static void setImageButtonImage(
            JButton button,
            String imageName,
            int width,
            int height) {
        File imageFile = findUiAsset("Buttons", imageName);
        try {
            BufferedImage image = ImageIO.read(imageFile);
            if (image == null) {
                showError(
                        "The audio control image could not be decoded: "
                                + imageFile.getAbsolutePath(),
                        "Audio control error");
                return;
            }

            BufferedImage displayImage = scaleImage(image, width, height);
            button.setIcon(new ImageIcon(displayImage));
            button.setRolloverIcon(new ImageIcon(createMenuButtonOverlay(
                    displayImage,
                    new Color(90, 235, 255),
                    0.35f)));
            button.setPressedIcon(new ImageIcon(createMenuButtonOverlay(
                    displayImage,
                    new Color(30, 190, 220),
                    0.55f)));
            button.setDisabledIcon(new ImageIcon(createMenuButtonOverlay(
                    displayImage,
                    Color.WHITE,
                    0.65f)));
        } catch (IOException exception) {
            showError(
                    "Could not load the audio control image: "
                            + imageFile.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Audio control error");
        }
    }

    private static void setTrimmedButtonImage(
            JButton button,
            String imageName,
            int width,
            int height) {
        BufferedImage image = loadUiImage("Buttons", imageName, "Button image error");
        if (image == null) {
            return;
        }

        Rectangle bounds = getVisibleImageBounds(image);
        BufferedImage croppedImage = image.getSubimage(
                bounds.x,
                bounds.y,
                bounds.width,
                bounds.height);
        BufferedImage displayImage = scaleImageToFit(croppedImage, width, height);
        button.setIcon(new ImageIcon(displayImage));
        button.setRolloverEnabled(true);
        button.setRolloverIcon(new ImageIcon(createMenuButtonOverlay(
                displayImage,
                new Color(222, 200, 160),
                0.45f)));
        button.setPressedIcon(new ImageIcon(displayImage));
        button.setDisabledIcon(new ImageIcon(displayImage));
    }

    private static Rectangle getVisibleImageBounds(BufferedImage image) {
        int left = image.getWidth();
        int top = image.getHeight();
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) > 8) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }
        if (right < left || bottom < top) {
            return new Rectangle(0, 0, image.getWidth(), image.getHeight());
        }

        int paddingX = Math.max(2, (right - left + 1) / 50);
        int paddingY = Math.max(2, (bottom - top + 1) / 50);
        left = Math.max(0, left - paddingX);
        top = Math.max(0, top - paddingY);
        right = Math.min(image.getWidth() - 1, right + paddingX);
        bottom = Math.min(image.getHeight() - 1, bottom + paddingY);
        return new Rectangle(left, top, right - left + 1, bottom - top + 1);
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

    private static JPanel createDialogueTab(
            CharacterDialoguePanel dialoguePanel,
            JButton backButton,
            JButton skipButton,
            JButton nextButton) {
        JPanel actions = new JPanel(new BorderLayout());
        actions.setOpaque(false);
        actions.add(backButton, BorderLayout.WEST);

        JPanel forwardActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        forwardActions.setOpaque(false);
        if (skipButton != null) {
            forwardActions.add(skipButton);
        }
        forwardActions.add(nextButton);
        actions.add(forwardActions, BorderLayout.EAST);

        JPanel tab = new ImageBackgroundPanel(
                DIALOGUE_TAB_BACKGROUND,
                new BorderLayout(0, 4));
        tab.setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));
        tab.add(dialoguePanel, BorderLayout.CENTER);
        tab.add(actions, BorderLayout.SOUTH);
        tab.setPreferredSize(new Dimension(0, 300));
        return tab;
    }

    public static void showDevMode(
            File levelDirectory,
            BooleanSupplier resetAction,
            Runnable backAction) {
        playBackgroundMusic("Levels.mp3");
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
        JPanel devContent = new JPanel(new GridBagLayout());
        devContent.setOpaque(false);
        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(background);
        content.setBorder(BorderFactory.createEmptyBorder(24, 48, 36, 48));
        JPanel muteBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        muteBar.setOpaque(false);
        muteBar.add(createMuteButton());
        content.add(muteBar, BorderLayout.NORTH);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1;
        constraints.insets = new Insets(0, 0, 24, 0);
        devContent.add(title, constraints);
        constraints.gridy = 1;
        constraints.insets = new Insets(0, 0, 30, 0);
        devContent.add(state, constraints);
        constraints.gridy = 2;
        constraints.insets = new Insets(0, 0, 0, 0);
        devContent.add(buttons, constraints);
        content.add(devContent, BorderLayout.CENTER);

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
        playBackgroundMusic("Levels.mp3");
        JFrame levelFrame = new JFrame("ASCEND - Archive");
        levelFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Color background = new Color(18, 24, 32);
        Color accent = new Color(33, 190, 170);
        JPanel levelList = new JPanel();
        levelList.setLayout(new BoxLayout(levelList, BoxLayout.Y_AXIS));
        levelList.setOpaque(false);

        JLabel previewImage = new JLabel("", SwingConstants.CENTER);
        previewImage.setForeground(Color.WHITE);
        previewImage.setFont(previewImage.getFont().deriveFont(Font.BOLD, 17f));
        JLabel previewDetails = new JLabel("", SwingConstants.CENTER);
        previewDetails.setForeground(Color.LIGHT_GRAY);

        JPanel previewFrame = new ImageBackgroundPanel(
                LEVEL_PREVIEW_FRAME,
                new BorderLayout(0, 6));
        previewFrame.setBorder(BorderFactory.createEmptyBorder(20, 20, 14, 20));
        previewFrame.add(previewImage, BorderLayout.CENTER);
        previewFrame.add(previewDetails, BorderLayout.SOUTH);

        JButton backButton = createArchiveNavigationButton(
                "Back.png", "Back", 132, 44);
        JButton nextButton = createArchiveNavigationButton(
                "Next.png", "Next", 132, 44);
        nextButton.setEnabled(false);

        JButton[] levelButtons = new JButton[levels.size()];
        File[] selectedLevel = {null};
        int[] selectedIndex = {-1};
        ImageIcon levelButtonIcon = LEVEL_BUTTON_FRAME == null
                ? null
                : new ImageIcon(scaleImage(LEVEL_BUTTON_FRAME, 330, 42));
        for (int i = 0; i < levels.size(); i++) {
            File level = levels.get(i);
            int levelIndex = i;
            boolean unlocked = Gameloop.isLevelUnlocked(levels, i);
            String lockedMessage = Gameloop.isAudioLevel(level)
                    ? "Complete " + Gameloop.IMAGE_LEVELS_REQUIRED_FOR_MUSIC
                            + " image levels to unlock music levels"
                    : "Complete the previous image level to unlock this level";
            JButton levelButton = new JButton(
                    "LEVEL " + (i + 1) + (unlocked ? "" : "   [LOCKED]"),
                    levelButtonIcon);
            levelButton.setFont(levelButton.getFont().deriveFont(Font.BOLD, 15f));
            levelButton.setForeground(Color.WHITE);
            levelButton.setHorizontalTextPosition(SwingConstants.CENTER);
            levelButton.setVerticalTextPosition(SwingConstants.CENTER);
            levelButton.setContentAreaFilled(false);
            levelButton.setBorderPainted(false);
            levelButton.setMargin(new Insets(0, 0, 0, 0));
            levelButton.setOpaque(false);
            levelButton.setFocusPainted(false);
            levelButton.setBorder(BorderFactory.createEmptyBorder());
            levelButton.setAlignmentX(Component.LEFT_ALIGNMENT);
            levelButton.setPreferredSize(new Dimension(330, 42));
            levelButton.setMinimumSize(new Dimension(0, 42));
            levelButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            levelButton.setToolTipText(unlocked
                    ? level.getName()
                    : lockedMessage);
            levelButtons[i] = levelButton;
            levelList.add(levelButton);
            if (i < levels.size() - 1) {
                levelList.add(Box.createVerticalStrut(8));
            }
            levelButton.addActionListener(event -> {
                selectedLevel[0] = level;
                selectedIndex[0] = levelIndex;
                nextButton.setEnabled(unlocked);
                nextButton.setToolTipText(unlocked
                        ? "Enter Level " + (levelIndex + 1)
                        : lockedMessage);
                for (int buttonIndex = 0; buttonIndex < levelButtons.length; buttonIndex++) {
                    levelButtons[buttonIndex].setForeground(
                            buttonIndex == levelIndex ? accent : Color.WHITE);
                }

                previewImage.setIcon(null);
                previewImage.setText("");
                if (Gameloop.isAudioLevel(level)) {
                    MusicTrackMetadata trackMetadata = loadMusicTrackMetadata(level);
                    BufferedImage cover = trackMetadata.coverFileName.isEmpty()
                            ? null
                            : loadMusicCover(trackMetadata.coverFileName);
                    if (cover == null) {
                        previewImage.setText("Cover unavailable");
                    } else {
                        previewImage.setIcon(new ImageIcon(scaleImageToFit(
                                cover,
                                420,
                                220)));
                    }
                    previewDetails.setText(
                            "<html><div style='text-align:center; width:420px'>"
                                    + "<b>" + escapeHtml(trackMetadata.title) + "</b><br>"
                                    + escapeHtml(trackMetadata.artist) + "<br>"
                                    + "LEVEL " + (levelIndex + 1)
                                    + (unlocked ? "" : "  |  LOCKED")
                                    + "</div></html>");
                } else {
                    BufferedImage image = loadLevelPreviewImage(level);
                    if (image == null) {
                        previewImage.setText("Preview unavailable");
                    } else {
                        previewImage.setIcon(new ImageIcon(scaleImageToFit(
                                image,
                                420,
                                220)));
                    }
                    previewDetails.setText(
                            "LEVEL " + (levelIndex + 1) + "  |  "
                                    + loadImageTitle(level)
                                    + (unlocked ? "" : "  |  LOCKED"));
                }
            });
        }

        if (levels.isEmpty()) {
            JLabel noLevels = new JLabel(
                    "No campaign levels are available.",
                    SwingConstants.CENTER);
            noLevels.setForeground(Color.LIGHT_GRAY);
            noLevels.setAlignmentX(Component.LEFT_ALIGNMENT);
            levelList.add(noLevels);
        }

        JScrollPane levelScroll = new JScrollPane(
                levelList,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        levelScroll.setBorder(BorderFactory.createEmptyBorder());
        levelScroll.setOpaque(false);
        levelScroll.getViewport().setOpaque(false);
        levelScroll.getVerticalScrollBar().setUnitIncrement(42);
        int levelScrollHeight = 4 * 42 + 3 * 8 + 4;
        levelScroll.setPreferredSize(new Dimension(350, levelScrollHeight));
        levelScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, levelScrollHeight));

        JPanel levelScrollContainer = new JPanel();
        levelScrollContainer.setLayout(new BoxLayout(levelScrollContainer, BoxLayout.Y_AXIS));
        levelScrollContainer.setOpaque(false);
        levelScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        levelScrollContainer.add(levelScroll);
        levelScrollContainer.add(Box.createVerticalGlue());

        JPanel extraActions = new JPanel();
        extraActions.setLayout(new FlowLayout(FlowLayout.LEFT, 8, 0));
        extraActions.setOpaque(false);
        if (!levels.isEmpty()) {
            JButton tutorialButton = new JButton(
                    tutorialCompleted ? "Replay Tutorial" : "Start Tutorial");
            tutorialButton.setFont(tutorialButton.getFont().deriveFont(Font.BOLD, 12f));
            tutorialButton.setForeground(Color.WHITE);
            tutorialButton.setBackground(new Color(13, 27, 35));
            tutorialButton.setFocusPainted(false);
            tutorialButton.setPreferredSize(new Dimension(150, 28));
            tutorialButton.addActionListener(event -> {
                levelFrame.dispose();
                tutorialAction.run();
            });
            extraActions.add(tutorialButton);
        }

        String[] finaleNames = {
            "Perfect Finale",
            "All Incorrect Finale",
            "Imperfect Quiz Finale",
            "Unanswered Finale"
        };
        int currentFinaleIndex = -1;
        if (!levels.isEmpty()) {
            int campaignFinaleIndex = Gameloop.getCampaignEndingIndex(levels);
            if (campaignFinaleIndex >= 0
                    && campaignFinaleIndex < unlockedFinales.length
                    && unlockedFinales[campaignFinaleIndex]) {
                currentFinaleIndex = campaignFinaleIndex;
            }
        }
        JButton endingButton = new JButton("Ending");
        endingButton.setFont(endingButton.getFont().deriveFont(Font.BOLD, 12f));
        endingButton.setPreferredSize(new Dimension(90, 28));
        endingButton.setFocusPainted(false);
        if (currentFinaleIndex < 0) {
            endingButton.setEnabled(false);
            endingButton.setToolTipText("Complete the campaign to unlock the ending");
        } else {
            final int finaleIndex = currentFinaleIndex;
            endingButton.addActionListener(event -> {
                levelFrame.dispose();
                finaleAction.accept(finaleIndex, finaleNames[finaleIndex]);
            });
        }
        extraActions.add(endingButton);

        JPanel levelSection = new JPanel(new BorderLayout(0, 8));
        levelSection.setOpaque(false);
        levelSection.setPreferredSize(new Dimension(350, 0));
        levelSection.setBorder(BorderFactory.createEmptyBorder(24, 0, 0, 0));
        levelSection.add(levelScrollContainer, BorderLayout.CENTER);
        levelSection.add(extraActions, BorderLayout.SOUTH);

        JPanel archiveContent = new JPanel(new BorderLayout(18, 10));
        archiveContent.setOpaque(false);
        archiveContent.add(levelSection, BorderLayout.WEST);
        archiveContent.add(previewFrame, BorderLayout.CENTER);

        JPanel navigation = new JPanel(new BorderLayout());
        navigation.setOpaque(false);
        navigation.add(backButton, BorderLayout.WEST);
        navigation.add(nextButton, BorderLayout.EAST);
        backButton.addActionListener(event -> {
            levelFrame.dispose();
            backAction.run();
        });
        nextButton.addActionListener(event -> {
            if (selectedLevel[0] == null || selectedIndex[0] < 0) {
                return;
            }
            levelFrame.dispose();
            selectAction.accept(selectedLevel[0], selectedIndex[0]);
        });

        JPanel archiveFrame = new ImageBackgroundPanel(
                ARCHIVES_FRAME,
                new BorderLayout(18, 10));
        archiveFrame.setBorder(BorderFactory.createEmptyBorder(54, 34, 24, 34));
        archiveFrame.add(archiveContent, BorderLayout.CENTER);
        archiveFrame.add(navigation, BorderLayout.SOUTH);
        archiveFrame.setPreferredSize(new Dimension(920, 420));

        JPanel content = new ImageBackgroundPanel(
                TAB_BACKGROUND,
                new BorderLayout());
        content.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        JPanel muteBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        muteBar.setOpaque(false);
        muteBar.add(createMuteButton());
        content.add(muteBar, BorderLayout.NORTH);
        JPanel archiveContainer = new JPanel(new GridBagLayout());
        archiveContainer.setOpaque(false);
        archiveContainer.add(archiveFrame);
        content.add(archiveContainer, BorderLayout.CENTER);
        levelFrame.setContentPane(content);
        levelFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(levelFrame);
        levelFrame.setLocationRelativeTo(null);
        levelFrame.setVisible(true);
    }

    private static JButton createArchiveNavigationButton(
            String imageName,
            String accessibleName,
            int width,
            int height) {
        JButton button = createImageButton(
                imageName,
                accessibleName,
                width,
                height,
                null,
                () -> { });
        return button == null ? new JButton(accessibleName) : button;
    }

    private static BufferedImage loadLevelPreviewImage(File level) {
        try {
            BufferedImage image = ImageIO.read(level);
            if (image == null) {
                showError(
                        "The level preview image could not be decoded: "
                                + level.getAbsolutePath(),
                        "Level preview error");
            }
            return image;
        } catch (IOException exception) {
            showError(
                    "Could not load the level preview image: "
                            + level.getAbsolutePath() + "\n"
                            + exception.getMessage(),
                    "Level preview error");
            return null;
        }
    }

    private static BufferedImage scaleImageToFit(
            BufferedImage image,
            int maxWidth,
            int maxHeight) {
        double scale = Math.min(
                (double) maxWidth / image.getWidth(),
                (double) maxHeight / image.getHeight());
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        return scaleImage(image, width, height);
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
        playBackgroundMusic("Game.mp3");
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
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        headerActions.setOpaque(false);
        headerActions.add(menuButton);
        headerActions.add(createMuteButton());
        headerPanel.add(headerActions, BorderLayout.WEST);
        JPanel levelStatus = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        levelStatus.setOpaque(false);
        levelStatus.add(progressLabel);
        levelStatus.add(timerLabel);
        headerPanel.add(levelStatus, BorderLayout.EAST);
        headerPanel.add(gameTitle, BorderLayout.CENTER);

        imageLabel.setPreferredSize(new Dimension(600, 330));
        imageLabel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        imageLabel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                refreshImageDisplay();
            }
        });
        JPanel framedImagePanel = new ImageBackgroundPanel(
                loadUiImage("Frames", "Media Notes Frame.png", "Image notes frame error"),
                new BorderLayout());
        framedImagePanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        framedImagePanel.add(imageLabel, BorderLayout.CENTER);
        framedImagePanel.setPreferredSize(new Dimension(620, 340));
        framedImagePanel.setOpaque(false);
        JPanel mediaFrame = new ImageBackgroundPanel(
                GLASSES_BACKGROUND,
                new GridBagLayout());
        mediaFrame.setPreferredSize(new Dimension(900, 395));
        mediaFrame.setMaximumSize(mediaFrame.getPreferredSize());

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
        descriptionFrame.setBorder(BorderFactory.createEmptyBorder(26, 18, 18, 18));
        descriptionFrame.add(descriptionScroll, BorderLayout.CENTER);
        descriptionFrame.setPreferredSize(new Dimension(230, 240));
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
        descriptionPanel.setPreferredSize(new Dimension(230, 330));
        if (imageDescriptionButton != null) {
            descriptionPanel.add(imageDescriptionButton, BorderLayout.NORTH);
        }
        descriptionPanel.add(descriptionFrame, BorderLayout.CENTER);
        descriptionPanel.add(triesLabel, BorderLayout.SOUTH);

        GridBagConstraints imageConstraints = new GridBagConstraints();
        imageConstraints.gridx = 0;
        imageConstraints.gridy = 0;
        imageConstraints.weightx = 0.72;
        imageConstraints.weighty = 1;
        imageConstraints.fill = GridBagConstraints.BOTH;
        imageConstraints.insets = new Insets(18, 24, 18, 8);
        mediaFrame.add(framedImagePanel, imageConstraints);
        GridBagConstraints descriptionOverlayConstraints = new GridBagConstraints();
        descriptionOverlayConstraints.gridx = 1;
        descriptionOverlayConstraints.gridy = 0;
        descriptionOverlayConstraints.weightx = 0.28;
        descriptionOverlayConstraints.weighty = 1;
        descriptionOverlayConstraints.fill = GridBagConstraints.VERTICAL;
        descriptionOverlayConstraints.anchor = GridBagConstraints.CENTER;
        descriptionOverlayConstraints.insets = new Insets(18, 8, 18, 24);
        mediaFrame.add(descriptionPanel, descriptionOverlayConstraints);

        JPanel playArea = new JPanel(new GridBagLayout());
        playArea.setOpaque(false);

        timerLabel.setForeground(new Color(201, 238, 221));
        timerLabel.setFont(timerLabel.getFont().deriveFont(Font.BOLD, 18f));
        JPanel mediaColumn = new JPanel();
        mediaColumn.setLayout(new BoxLayout(mediaColumn, BoxLayout.Y_AXIS));
        mediaColumn.setOpaque(false);
        mediaColumn.add(Box.createVerticalGlue());
        mediaColumn.add(mediaFrame);
        mediaFrame.setAlignmentX(Component.CENTER_ALIGNMENT);
        mediaColumn.add(Box.createVerticalGlue());

        GridBagConstraints mediaConstraints = new GridBagConstraints();
        mediaConstraints.gridx = 0;
        mediaConstraints.gridy = 0;
        mediaConstraints.weightx = 1;
        mediaConstraints.weighty = 1;
        mediaConstraints.fill = GridBagConstraints.BOTH;
        mediaConstraints.anchor = GridBagConstraints.CENTER;
        playArea.add(mediaColumn, mediaConstraints);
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
        setTrimmedButtonImage(revealImageButton, "Hint.png", 280, 185);
        updateRevealImageButton();
        revealImageButton.setBorderPainted(false);
        revealImageButton.setContentAreaFilled(false);
        revealImageButton.setFocusPainted(false);
        revealImageButton.setMargin(new Insets(0, 0, 0, 0));
        revealImageButton.setPreferredSize(new Dimension(280, 185));
        revealImageButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        hintCountLabel.setForeground(new Color(226, 239, 242));
        hintCountLabel.setFont(hintCountLabel.getFont().deriveFont(Font.BOLD, 12f));
        hintCountLabel.setPreferredSize(new Dimension(48, 36));

        DecisionControl decisionControl = new DecisionControl();
        decisionControl.setActions(
                () -> {
                    imageTimer.stop();
                    approveAction.run();
                },
                () -> {
                    imageTimer.stop();
                    disapproveAction.run();
                });

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 20, 0));
        footer.setOpaque(false);
        JPanel hintTab = new JPanel(new FlowLayout(FlowLayout.CENTER, 3, 0));
        hintTab.setOpaque(false);
        hintTab.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 0));
        hintTab.add(revealImageButton);
        hintTab.add(hintCountLabel);
        footer.add(hintTab);
        footer.add(decisionControl);
        footer.setPreferredSize(new Dimension(0, 195));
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

    private static final class DecisionControl extends JComponent {
        private final BufferedImage displayImage;
        private final Polygon approveRegion;
        private final Polygon rejectRegion;
        private Runnable approveAction = () -> { };
        private Runnable rejectAction = () -> { };
        private int hoveredDecision = -1;
        private int pressedDecision = -1;

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleDecisionControl();
            }
            return accessibleContext;
        }

        protected class AccessibleDecisionControl extends AccessibleJComponent {
            @Override
            public javax.accessibility.AccessibleRole getAccessibleRole() {
                return javax.accessibility.AccessibleRole.PANEL;
            }
        }

        private DecisionControl() {
            BufferedImage sourceImage = loadUiImage(
                    "Buttons",
                    "approve reject.png",
                    "Decision button error");
            if (sourceImage == null) {
                displayImage = null;
                approveRegion = new Polygon(
                        new int[] {0, 140, 140, 0},
                        new int[] {0, 0, 80, 80},
                        4);
                rejectRegion = new Polygon(
                        new int[] {140, 280, 280, 140},
                        new int[] {0, 0, 80, 80},
                        4);
                setPreferredSize(new Dimension(280, 80));
            } else {
                Rectangle bounds = getVisibleImageBounds(sourceImage);
                BufferedImage croppedImage = sourceImage.getSubimage(
                        bounds.x,
                        bounds.y,
                        bounds.width,
                        bounds.height);
                displayImage = scaleImageToFit(croppedImage, 280, 185);
                approveRegion = createRegion(
                        bounds,
                        displayImage.getWidth(),
                        displayImage.getHeight(),
                        new int[] {
                            107, 145, 182, 219, 252, 272, 269, 242, 200, 163, 137, 116, 104
                        },
                        new int[] {
                            128, 111, 123, 130, 143, 179, 193, 208, 220, 230, 225, 208, 182
                        });
                rejectRegion = createRegion(
                        bounds,
                        displayImage.getWidth(),
                        displayImage.getHeight(),
                        new int[] {
                            254, 277, 310, 339, 359, 373, 386, 387, 363, 334, 305, 282, 264, 255
                        },
                        new int[] {
                            90, 82, 73, 74, 91, 116, 143, 156, 166, 174, 174, 164, 151, 131
                        });
                setPreferredSize(new Dimension(displayImage.getWidth(), displayImage.getHeight()));
            }
            setMinimumSize(getPreferredSize());
            setMaximumSize(getPreferredSize());
            setOpaque(false);
            setFocusable(true);
            setToolTipText("Green: Approve  |  Red: Reject");
            getAccessibleContext().setAccessibleName("Approve or reject");
            getAccessibleContext().setAccessibleDescription(
                    "Click the green button to approve or the red button to reject. "
                            + "Keyboard shortcuts: A to approve, R to reject.");
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    updateHover(decisionAt(event.getPoint()));
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    if (SwingUtilities.isLeftMouseButton(event) && isEnabled()) {
                        requestFocusInWindow();
                        pressedDecision = decisionAt(event.getPoint());
                    }
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    int releasedDecision = decisionAt(event.getPoint());
                    if (pressedDecision >= 0 && pressedDecision == releasedDecision) {
                        invokeDecision(releasedDecision);
                    }
                    pressedDecision = -1;
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    updateHover(-1);
                    pressedDecision = -1;
                }
            });
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    updateHover(decisionAt(event.getPoint()));
                }

                @Override
                public void mouseDragged(MouseEvent event) {
                    updateHover(decisionAt(event.getPoint()));
                }
            });
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_A, 0), "approve");
            getActionMap().put("approve", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    invokeDecision(0);
                }
            });
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_R, 0), "reject");
            getActionMap().put("reject", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    invokeDecision(1);
                }
            });
        }

        private static Polygon createRegion(
                Rectangle cropBounds,
                int width,
                int height,
                int[] sourceX,
                int[] sourceY) {
            int[] displayX = new int[sourceX.length];
            int[] displayY = new int[sourceY.length];
            for (int i = 0; i < sourceX.length; i++) {
                displayX[i] = (int) Math.round(
                        (sourceX[i] - cropBounds.x) * width / (double) cropBounds.width);
                displayY[i] = (int) Math.round(
                        (sourceY[i] - cropBounds.y) * height / (double) cropBounds.height);
            }
            return new Polygon(displayX, displayY, displayX.length);
        }

        private void setActions(Runnable approveAction, Runnable rejectAction) {
            this.approveAction = approveAction;
            this.rejectAction = rejectAction;
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            if (!enabled) {
                hoveredDecision = -1;
            }
            setCursor(Cursor.getPredefinedCursor(
                    enabled && hoveredDecision >= 0
                            ? Cursor.HAND_CURSOR
                            : Cursor.DEFAULT_CURSOR));
            repaint();
        }

        private int decisionAt(Point point) {
            if (!isEnabled()) {
                return -1;
            }
            boolean overApprove = approveRegion.contains(point);
            boolean overReject = rejectRegion.contains(point);
            if (overApprove && overReject) {
                return point.distance(approveRegion.getBounds().getCenterX(),
                        approveRegion.getBounds().getCenterY())
                        <= point.distance(rejectRegion.getBounds().getCenterX(),
                                rejectRegion.getBounds().getCenterY())
                        ? 0
                        : 1;
            }
            return overApprove ? 0 : overReject ? 1 : -1;
        }

        private void updateHover(int decision) {
            if (hoveredDecision != decision) {
                hoveredDecision = decision;
                setCursor(Cursor.getPredefinedCursor(
                        isEnabled() && decision >= 0
                                ? Cursor.HAND_CURSOR
                                : Cursor.DEFAULT_CURSOR));
                setToolTipText(decision == 0
                        ? "Approve"
                        : decision == 1 ? "Reject" : "Green: Approve  |  Red: Reject");
                repaint();
            }
        }

        private void invokeDecision(int decision) {
            if (!isEnabled()) {
                return;
            }
            if (decision == 0) {
                approveAction.run();
            } else {
                rejectAction.run();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D canvas = (Graphics2D) graphics.create();
            try {
                if (displayImage == null) {
                    int halfWidth = getWidth() / 2;
                    canvas.setColor(new Color(87, 181, 154));
                    canvas.fill(approveRegion);
                    canvas.setColor(new Color(192, 101, 111));
                    canvas.fill(rejectRegion);
                    canvas.setColor(Color.WHITE);
                    canvas.drawString("Approve", 38, 45);
                    canvas.drawString("Reject", halfWidth + 42, 45);
                } else {
                    canvas.drawImage(displayImage, 0, 0, getWidth(), getHeight(), null);
                    if (hoveredDecision >= 0 && isEnabled()) {
                        canvas.setClip(hoveredDecision == 0 ? approveRegion : rejectRegion);
                        canvas.setComposite(AlphaComposite.SrcAtop.derive(0.48f));
                        canvas.setColor(hoveredDecision == 0
                                ? new Color(205, 255, 215)
                                : new Color(255, 215, 205));
                        canvas.fillRect(0, 0, getWidth(), getHeight());
                    } else if (!isEnabled()) {
                        canvas.setComposite(AlphaComposite.SrcAtop.derive(0.45f));
                        canvas.setColor(Color.GRAY);
                        canvas.fillRect(0, 0, getWidth(), getHeight());
                    }
                }
                if (hasFocus()) {
                    canvas.setClip(null);
                    canvas.setComposite(AlphaComposite.SrcOver);
                    canvas.setColor(new Color(90, 235, 255));
                    canvas.setStroke(new BasicStroke(2f));
                    canvas.drawRect(1, 1, getWidth() - 3, getHeight() - 3);
                }
            } finally {
                canvas.dispose();
            }
        }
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
        showGameMenu(
                owner,
                gameTimer,
                resumeAction,
                returnToMenu,
                returnToLevels,
                restartAction,
                true);
    }

    private static void showGameMenu(
            JFrame owner,
            Timer gameTimer,
            Runnable resumeAction,
            Runnable returnToMenu,
            Runnable returnToLevels,
            Runnable restartAction,
            boolean includeRestart) {
        if (gameTimer != null) {
            gameTimer.stop();
        }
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
        if (includeRestart) {
            addMenuButton(options, restartButton, 8);
        }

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

        playMusicLevelBackgroundMusic("Game.mp3");
        JFrame musicFrame = getGameFrame();
        clearEndSequenceKeyBinding(musicFrame);
        MusicTrackMetadata trackMetadata = loadMusicTrackMetadata(musicFile);
        BufferedImage trackCover = trackMetadata.coverFileName.isEmpty()
                ? null
                : loadMusicCover(trackMetadata.coverFileName);

        Color accent = new Color(33, 190, 170);
        JPanel content = new ImageBackgroundPanel(
                GAME_BACKGROUND,
                new BorderLayout(12, 8));
        content.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));

        JLabel progressLabel = new JLabel(
                "Level " + levelNumber + " of " + levelCount,
                SwingConstants.CENTER);
        progressLabel.setForeground(new Color(211, 235, 239));
        progressLabel.setFont(progressLabel.getFont().deriveFont(Font.BOLD, 14f));
        JLabel triesLabel = new JLabel("Tries: 1", SwingConstants.CENTER);
        triesLabel.setForeground(new Color(211, 235, 239));
        JLabel timerLabel = new JLabel("Time: 30s", SwingConstants.CENTER);
        timerLabel.setForeground(new Color(201, 238, 221));
        timerLabel.setFont(timerLabel.getFont().deriveFont(Font.BOLD, 18f));

        JButton menuButton = createImageButton(
                "Pause Button.png",
                "Pause",
                52,
                24,
                null,
                () -> { });
        menuButton.setToolTipText("Pause");
        JButton toggleHintButton = createImageButton(
                "Dropdown Description Button.png",
                "Show description",
                180,
                50,
                null,
                () -> { });
        JButton playButton = createImageButton(
                "Button Play.png",
                "Play 2-second hint",
                48,
                48,
                null,
                () -> { });
        playButton.setText("2 sec");
        playButton.setHorizontalTextPosition(SwingConstants.CENTER);
        playButton.setVerticalTextPosition(SwingConstants.BOTTOM);
        playButton.setForeground(new Color(226, 239, 242));
        playButton.setFont(playButton.getFont().deriveFont(Font.BOLD, 11f));
        playButton.setPreferredSize(new Dimension(58, 68));
        playButton.setMinimumSize(playButton.getPreferredSize());
        playButton.setMaximumSize(playButton.getPreferredSize());
        JButton hintButton = createImageButton(
                "Forward Button 5.png",
                "Play 5-second hint",
                48,
                48,
                null,
                () -> { });
        hintButton.setPreferredSize(playButton.getPreferredSize());
        hintButton.setMinimumSize(playButton.getPreferredSize());
        hintButton.setMaximumSize(playButton.getPreferredSize());
        DecisionControl decisionControl = new DecisionControl();
        JProgressBar musicProgressBar = new JProgressBar(0, 1000);
        musicProgressBar.setStringPainted(true);
        musicProgressBar.setForeground(accent);
        musicProgressBar.setOpaque(false);
        musicProgressBar.setValue(0);
        musicProgressBar.setString(formatMusicTime(0) + " / " + formatMusicTime(2));
        JTextArea hintText = new JTextArea(Gameloop.getDescription(musicFile));
        hintText.setLineWrap(true);
        hintText.setWrapStyleWord(true);
        hintText.setEditable(false);
        hintText.setFocusable(false);
        hintText.setOpaque(false);
        hintText.setForeground(new Color(226, 239, 242));
        hintText.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        JPanel descriptionFrame = new ImageBackgroundPanel(
                loadUiImage("Frames", "Description Frame.png", "Description frame error"),
                new BorderLayout());
        descriptionFrame.setBorder(BorderFactory.createEmptyBorder(26, 18, 18, 18));
        descriptionFrame.add(createTextScrollPane(hintText), BorderLayout.CENTER);
        descriptionFrame.setPreferredSize(new Dimension(230, 240));
        descriptionFrame.setVisible(false);
        JPanel descriptionPanel = new JPanel(new BorderLayout(0, 6));
        descriptionPanel.setOpaque(false);
        descriptionPanel.setPreferredSize(new Dimension(230, 330));
        descriptionPanel.add(toggleHintButton, BorderLayout.NORTH);
        descriptionPanel.add(descriptionFrame, BorderLayout.CENTER);
        descriptionPanel.add(triesLabel, BorderLayout.SOUTH);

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
            hintButton.setEnabled(false);
            decisionControl.setEnabled(false);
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
                    returnToMenu,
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
            String playActionName = "Play " + clipLength + "-second hint";
            playButton.setText(clipLength + " sec");
            playButton.setName(playActionName);
            playButton.getAccessibleContext().setAccessibleName(playActionName);
            playButton.setToolTipText(playActionName);
            try {
                playback[0] = new ProcessBuilder(
                        vlcExecutable,
                        "--intf=dummy",
                        "--no-one-instance",
                        "--no-video",
                        "--volume=256",
                        "--play-and-exit",
                        "--start-time=0",
                        "--stop-time=" + clipLength,
                        musicFile.getAbsolutePath())
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
                AUDIO_PROCESSES.add(playback[0]);
                Process activePlayback = playback[0];
                playbackStartedAt[0] = System.currentTimeMillis();
                activeClipLength[0] = clipLength;
                musicProgressBar.setValue(0);
                musicProgressBar.setString(
                        formatMusicTime(0) + " / " + formatMusicTime(clipLength));
                playButton.setEnabled(false);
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
                    }
                });
                playbackTimer[0].start();
                Thread playbackMonitor = new Thread(() -> {
                    try {
                        int exitCode = activePlayback.waitFor();
                        AUDIO_PROCESSES.remove(activePlayback);
                        SwingUtilities.invokeLater(() -> {
                            if (playback[0] == activePlayback) {
                                stopPlayback.run();
                                if (exitCode != 0) {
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
        decisionControl.setActions(approve, disapprove);
        playButton.addActionListener(event -> playClue.run());
        hintButton.addActionListener(event -> {
            if (secondsRemaining[0] <= 0 || hintIndex[0] >= clipLengths.length - 1) {
                return;
            }
            hintIndex[0]++;
            if (hintIndex[0] == clipLengths.length - 1) {
                hintButton.setEnabled(false);
                hintButton.setToolTipText("All hints used");
            } else {
                setImageButtonImage(hintButton, "Forward Button 10.png", 48, 48);
                hintButton.setToolTipText("Play 10-second hint");
                hintButton.getAccessibleContext().setAccessibleName("Play 10-second hint");
            }
            playClue.run();
        });
        menuButton.addActionListener(event -> {
            if (playback[0] != null) {
                stopPlayback.run();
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
            boolean showDescription = !descriptionFrame.isVisible();
            descriptionFrame.setVisible(showDescription);
            imageDescriptionButtonText(toggleHintButton, showDescription);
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

        JLabel gameTitle = new JLabel("ASCEND", SwingConstants.CENTER);
        gameTitle.setForeground(new Color(211, 235, 239));
        gameTitle.setFont(gameTitle.getFont().deriveFont(Font.BOLD, 18f));
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        headerActions.setOpaque(false);
        headerActions.add(menuButton);
        headerActions.add(createMuteButton());
        headerPanel.add(headerActions, BorderLayout.WEST);
        JPanel levelStatus = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        levelStatus.setOpaque(false);
        levelStatus.add(progressLabel);
        levelStatus.add(timerLabel);
        headerPanel.add(levelStatus, BorderLayout.EAST);
        headerPanel.add(gameTitle, BorderLayout.CENTER);

        JPanel framedAudioPanel = new ImageBackgroundPanel(
                MEDIA_FRAME,
                new BorderLayout(0, 8));
        framedAudioPanel.setBorder(BorderFactory.createEmptyBorder(42, 42, 34, 42));
        framedAudioPanel.setPreferredSize(new Dimension(620, 340));
        JLabel coverLabel = new JLabel();
        coverLabel.setHorizontalAlignment(SwingConstants.CENTER);
        coverLabel.setPreferredSize(new Dimension(160, 160));
        if (trackCover != null) {
            coverLabel.setIcon(new ImageIcon(scaleImageToFit(trackCover, 160, 160)));
        } else {
            coverLabel.setText("Cover unavailable");
            coverLabel.setForeground(new Color(226, 239, 242));
        }
        JLabel songTitleLabel = new JLabel(trackMetadata.title);
        songTitleLabel.setForeground(new Color(226, 239, 242));
        songTitleLabel.setFont(songTitleLabel.getFont().deriveFont(Font.BOLD, 21f));
        JLabel artistLabel = new JLabel("Artist: " + trackMetadata.artist);
        artistLabel.setForeground(new Color(211, 235, 239));
        artistLabel.setFont(artistLabel.getFont().deriveFont(Font.PLAIN, 16f));
        JPanel trackTextPanel = new JPanel();
        trackTextPanel.setLayout(new BoxLayout(trackTextPanel, BoxLayout.Y_AXIS));
        trackTextPanel.setOpaque(false);
        trackTextPanel.add(songTitleLabel);
        trackTextPanel.add(Box.createVerticalStrut(10));
        trackTextPanel.add(artistLabel);
        JPanel trackDetailsPanel = new JPanel(new BorderLayout(18, 0));
        trackDetailsPanel.setOpaque(false);
        trackDetailsPanel.add(coverLabel, BorderLayout.WEST);
        trackDetailsPanel.add(trackTextPanel, BorderLayout.CENTER);
        JPanel playbackControls = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        playbackControls.setOpaque(false);
        playbackControls.add(playButton);
        playbackControls.add(hintButton);
        musicProgressBar.setAlignmentX(Component.CENTER_ALIGNMENT);
        musicProgressBar.setMaximumSize(new Dimension(500, 24));
        JPanel audioContent = new JPanel();
        audioContent.setLayout(new BoxLayout(audioContent, BoxLayout.Y_AXIS));
        audioContent.setOpaque(false);
        audioContent.add(trackDetailsPanel);
        audioContent.add(Box.createVerticalStrut(8));
        audioContent.add(playbackControls);
        audioContent.add(Box.createVerticalStrut(6));
        audioContent.add(musicProgressBar);
        framedAudioPanel.add(audioContent, BorderLayout.CENTER);
        JPanel mediaFrame = new ImageBackgroundPanel(
                GLASSES_BACKGROUND,
                new GridBagLayout());
        mediaFrame.setPreferredSize(new Dimension(900, 395));
        mediaFrame.setMaximumSize(mediaFrame.getPreferredSize());
        GridBagConstraints audioConstraints = new GridBagConstraints();
        audioConstraints.gridx = 0;
        audioConstraints.gridy = 0;
        audioConstraints.weightx = 0.72;
        audioConstraints.weighty = 1;
        audioConstraints.fill = GridBagConstraints.BOTH;
        audioConstraints.insets = new Insets(18, 24, 18, 8);
        mediaFrame.add(framedAudioPanel, audioConstraints);
        GridBagConstraints descriptionConstraints = new GridBagConstraints();
        descriptionConstraints.gridx = 1;
        descriptionConstraints.gridy = 0;
        descriptionConstraints.weightx = 0.28;
        descriptionConstraints.weighty = 1;
        descriptionConstraints.fill = GridBagConstraints.VERTICAL;
        descriptionConstraints.anchor = GridBagConstraints.CENTER;
        descriptionConstraints.insets = new Insets(18, 8, 18, 24);
        mediaFrame.add(descriptionPanel, descriptionConstraints);

        timerLabel.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        JPanel mediaColumn = new JPanel();
        mediaColumn.setLayout(new BoxLayout(mediaColumn, BoxLayout.Y_AXIS));
        mediaColumn.setOpaque(false);
        mediaColumn.add(Box.createVerticalGlue());
        mediaColumn.add(mediaFrame);
        mediaFrame.setAlignmentX(Component.CENTER_ALIGNMENT);
        mediaColumn.add(Box.createVerticalGlue());
        JPanel playArea = new JPanel(new GridBagLayout());
        playArea.setOpaque(false);
        GridBagConstraints mediaConstraints = new GridBagConstraints();
        mediaConstraints.gridx = 0;
        mediaConstraints.gridy = 0;
        mediaConstraints.weightx = 1;
        mediaConstraints.weighty = 1;
        mediaConstraints.fill = GridBagConstraints.BOTH;
        mediaConstraints.anchor = GridBagConstraints.CENTER;
        playArea.add(mediaColumn, mediaConstraints);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(decisionControl, BorderLayout.EAST);
        content.add(headerPanel, BorderLayout.NORTH);
        content.add(playArea, BorderLayout.CENTER);
        content.add(footer, BorderLayout.SOUTH);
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
        TutorialPage[][] pagesByEnding = loadFinalPages("finals.txt");
        if (pagesByEnding == null) {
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
        String[] endingTracks = {"Happy.mp3", "Bad.mp3", "Normal.mp3", "Fired.mp3"};
        playBackgroundMusic("Endings\\" + endingTracks[finaleIndex]);
        TutorialPage[] pages = pagesByEnding[finaleIndex];

        JFrame endingFrame = getGameFrame();
        clearEndSequenceKeyBinding(endingFrame);
        endingFrame.setTitle("ASCEND - " + finaleNames[finaleIndex]);

        Color background = new Color(18, 24, 32);
        JPanel content = new ImageBackgroundPanel(
                TAB_BACKGROUND,
                new BorderLayout(0, 12));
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
        header.add(createMuteButton(), BorderLayout.WEST);
        header.add(title, BorderLayout.NORTH);
        header.add(progressLabel, BorderLayout.SOUTH);

        CharacterDialoguePanel dialoguePanel = new CharacterDialoguePanel(background, false);
        dialoguePanel.setPreferredSize(new Dimension(0, 195));
        JPanel centerPanel = new JPanel(new BorderLayout());
        centerPanel.setOpaque(false);

        JButton backButton = createImageButton(
                "Back.png",
                "Back to Levels",
                170,
                56,
                null,
                () -> { });
        JButton continueButton = createImageButton(
                "Next.png",
                "Next",
                170,
                56,
                null,
                () -> { });
        if (backButton == null || continueButton == null) {
            backAction.run();
            return;
        }
        JPanel dialogueTab = createDialogueTab(
                dialoguePanel,
                backButton,
                null,
                continueButton);

        int[] currentPage = {0};
        Runnable showPage = () -> {
            dialoguePanel.showPage(pages[currentPage[0]]);
            progressLabel.setText(
                    "Finale " + (currentPage[0] + 1) + " of " + pages.length);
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
        centerPanel.add(dialogueTab, BorderLayout.SOUTH);
        showPage.run();
        endingFrame.setContentPane(content);
        endingFrame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        lockWindowSize(endingFrame);
        endingFrame.setLocationRelativeTo(null);
        endingFrame.setVisible(true);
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
            progressLabel.setText(
                    imageNumber + " of " + totalImages + " — " + loadImageTitle(file));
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
        int displayWidth = Math.max(
                1,
                (int) Math.round(currentImage.getWidth() * scale));
        int displayHeight = Math.max(
                1,
                (int) Math.round(currentImage.getHeight() * scale));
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
        String hintStatus = imageRevealsRemaining + " left";
        hintCountLabel.setText(hintStatus);
        revealImageButton.setText("");
        revealImageButton.setEnabled(
                imageRevealsRemaining > 0 && !currentImageRevealed && originalImage != null);
        revealImageButton.setToolTipText("Use hint (" + hintStatus + ")");
        revealImageButton.getAccessibleContext().setAccessibleName(
                "Use hint, " + hintStatus);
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
            Runnable returnToMenu,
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
                returnToMenu,
                returnToLevels,
                finalButtonText,
                null,
                keepGameWindowOpen);
    }

    private static void showEndSequence(
            JFrame resultFrame,
            java.util.List<String> resultPages,
            String scoreSummary,
            Runnable returnToMenu,
            Runnable returnToLevels,
            String finalButtonText,
            File fullMusicTrack,
            boolean keepGameWindowOpen) {
        BACKGROUND_MUSIC.setMusicLevelActive(false);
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
                SCORE_FRAME,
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
        notesConstraints.insets = new Insets(36, 0, 0, 6);
        pagePanel.add(notesPanel, notesConstraints);
        GridBagConstraints mediaConstraints = new GridBagConstraints();
        mediaConstraints.gridx = 1;
        mediaConstraints.gridy = 0;
        mediaConstraints.weightx = 0.32;
        mediaConstraints.weighty = 1;
        mediaConstraints.fill = GridBagConstraints.BOTH;
        mediaConstraints.insets = new Insets(0, 6, 0, 0);
        pagePanel.add(mediaPanel, mediaConstraints);

        JButton pauseButton = createImageButton(
                "Pause Button.png",
                "Pause",
                52,
                24,
                null,
                () -> {
                    showGameMenu(
                            resultFrame,
                            null,
                            () -> { },
                            returnToMenu,
                            returnToLevels,
                            () -> { },
                            false);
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
        if (pauseButton != null) {
            actions.add(pauseButton, BorderLayout.WEST);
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
                    AUDIO_PROCESSES.add(fullTrackPlayback[0]);
                    Process activePlayback = fullTrackPlayback[0];
                    playFullTrackButton.setText("Stop Full Song");
                    Thread playbackMonitor = new Thread(() -> {
                        try {
                            int exitCode = activePlayback.waitFor();
                            AUDIO_PROCESSES.remove(activePlayback);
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
        framedContent.setBorder(BorderFactory.createEmptyBorder(120, 34, 24, 34));
        framedContent.add(pagePanel, BorderLayout.CENTER);
        framedContent.add(footer, BorderLayout.SOUTH);
        JPanel sequenceHeader = new JPanel(new BorderLayout());
        sequenceHeader.setOpaque(false);
        sequenceHeader.add(createMuteButton(), BorderLayout.WEST);
        sequenceHeader.add(sequenceLabel, BorderLayout.CENTER);
        sequencePanel.add(sequenceHeader, BorderLayout.NORTH);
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
                MusicTrackMetadata trackMetadata = loadMusicTrackMetadata(fullMusicTrack);
                BufferedImage trackCover = trackMetadata.coverFileName.isEmpty()
                        ? null
                        : loadMusicCover(trackMetadata.coverFileName);
                JLabel coverLabel = new JLabel("", SwingConstants.CENTER);
                coverLabel.setPreferredSize(new Dimension(220, 180));
                if (trackCover == null) {
                    coverLabel.setText("Cover unavailable");
                    coverLabel.setForeground(Color.WHITE);
                } else {
                    coverLabel.setIcon(new ImageIcon(scaleImageToFit(trackCover, 220, 180)));
                }
                JLabel trackDetails = new JLabel(
                        "<html><div style='text-align:center'>"
                                + escapeHtml(trackMetadata.title) + "<br>"
                                + escapeHtml(trackMetadata.artist)
                                + "</div></html>",
                        SwingConstants.CENTER);
                trackDetails.setForeground(Color.WHITE);
                JPanel audioMedia = new JPanel(new BorderLayout(0, 8));
                audioMedia.setOpaque(false);
                audioMedia.add(coverLabel, BorderLayout.CENTER);
                audioMedia.add(trackDetails, BorderLayout.SOUTH);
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
        pauseButton.setToolTipText("Pause");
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
