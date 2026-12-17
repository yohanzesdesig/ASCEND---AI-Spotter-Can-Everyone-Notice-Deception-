package ASCEND;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

public class Gameloop {
    private static final int MAX_TRIES = 1;
    private static final int MAX_CAMPAIGN_HINTS = 5;
    private static final Map<String, Boolean> CORRECT_ANSWERS = createAnswerKey();
    private static final Preferences PROGRESS = Preferences.userNodeForPackage(Gameloop.class);

    private final List<File> images;
    private final Map<String, String> descriptions;
    private final Map<String, String> endDescriptions;
    private final int levelIndex;
    private final Runnable returnToLevels;
    private final String resultsButtonText;
    private final IntConsumer autoplayScoreAction;
    private final boolean campaignHintBudget;
    private final boolean[] decisions;
    private final boolean[] reviewed;
    private final boolean[] correctAnswers;
    private final boolean[] answerKnown;
    private final boolean[] blurredImages;
    private final UI ui;
    private int currentImage;
    private int correctCount;
    private int triesRemaining = MAX_TRIES;

    private Gameloop(
            List<File> images,
            int levelIndex,
            Runnable returnToLevels,
            Runnable returnToLevelMenu,
            Runnable returnToMenu,
            String resultsButtonText,
            IntConsumer autoplayScoreAction,
            Runnable restartAction,
            boolean campaignHintBudget) {
        this.images = images;
        this.descriptions = loadDescriptions(images.get(0).getParentFile());
        this.endDescriptions = loadEndDescriptions(images.get(0).getParentFile());
        this.levelIndex = levelIndex;
        this.campaignHintBudget = campaignHintBudget;
        this.returnToLevels = returnToLevels;
        this.resultsButtonText = resultsButtonText;
        this.autoplayScoreAction = autoplayScoreAction;
        this.decisions = new boolean[images.size()];
        this.reviewed = new boolean[images.size()];
        this.correctAnswers = new boolean[images.size()];
        this.answerKnown = new boolean[images.size()];
        this.blurredImages = new boolean[images.size()];
        Random random = new Random();
        for (int i = 0; i < images.size(); i++) {
            Boolean answer = getCorrectAnswer(images.get(i));
            if (answer != null) {
                answerKnown[i] = true;
                correctAnswers[i] = answer;
            }
            blurredImages[i] = random.nextBoolean();
        }
        this.ui = new UI(
                () -> recordDecision(true),
                () -> recordDecision(false),
                this::recordTimeout,
                returnToMenu,
                returnToLevelMenu,
                restartAction,
                getInitialHintCount(images.get(0), campaignHintBudget),
                createHintConsumer(images.get(0), campaignHintBudget));
        showCurrentImage();
    }

    public static void game(String[] args) {
        game(args, () -> { }, () -> Menu.show(args));
    }

    public static void game(
            String[] args,
            Runnable returnToLevels,
            Runnable returnToMenu) {
        String[] gameArgs = args.clone();
        UI.launch(() -> {
            List<File> images = getLevelImages(gameArgs);
            if (images.isEmpty()) {
                return;
            }

            new Gameloop(
                    images,
                    -1,
                    returnToLevels,
                    returnToLevels,
                    returnToMenu,
                    "Back to Levels",
                    correctCount -> { },
                    () -> game(gameArgs, returnToLevels, returnToMenu),
                    false);
        });
    }

    public static List<File> getLevelImages(String[] args) {
        return findImages(getLevelDirectory(args));
    }

    public static List<File> getCampaignLevels(String[] args) {
        return getCampaignLevels(getLevelDirectory(args));
    }

    public static List<File> getCampaignLevels(File imageDirectory) {
        List<File> levels = new ArrayList<>();
        File[] images = listMediaFiles(imageDirectory, false);
        if (images != null) {
            Arrays.sort(images,
                    (first, second) -> first.getName().compareToIgnoreCase(second.getName()));
            for (File image : images) {
                if (getCorrectAnswer(image) != null
                        && !isMatchingRealReveal(image, images)) {
                    levels.add(image);
                }
            }
        } else {
            UI.showError(
                    "Could not read the image folder: " + imageDirectory.getAbsolutePath(),
                    "Folder error");
        }

        File audioDirectory = new File(imageDirectory.getAbsoluteFile().getParentFile(), "Audio");
        File[] audioFiles = listMediaFiles(audioDirectory, true);
        if (audioFiles != null) {
            Arrays.sort(audioFiles,
                    (first, second) -> first.getName().compareToIgnoreCase(second.getName()));
            levels.addAll(Arrays.asList(audioFiles));
        } else {
            UI.showError(
                    "Could not read the audio folder: " + audioDirectory.getAbsolutePath(),
                    "Folder error");
        }
        return levels;
    }

    private static boolean isMatchingRealReveal(File image, File[] images) {
        String number = numberedImage(image, "REAL");
        if (number == null) {
            return false;
        }
        for (File candidate : images) {
            if (number.equals(numberedImage(candidate, "AI"))) {
                return true;
            }
        }
        return false;
    }

    private static String numberedImage(File image, String prefix) {
        String name = image.getName();
        int extensionSeparator = name.lastIndexOf('.');
        String numberedPrefix = prefix + "_";
        if (extensionSeparator <= numberedPrefix.length()
                || !name.regionMatches(true, 0, numberedPrefix, 0, numberedPrefix.length())) {
            return null;
        }

        String number = name.substring(numberedPrefix.length(), extensionSeparator);
        if (!number.matches("\\d+")) {
            return null;
        }
        return number.replaceFirst("^0+(?!$)", "");
    }

    public static File getCampaignDirectory(File media) {
        File parent = media.getAbsoluteFile().getParentFile();
        return "Audio".equalsIgnoreCase(parent.getName())
                ? new File(parent.getParentFile(), "Pics")
                : parent;
    }

    public static File getLevelDirectory(String[] args) {
        return args.length > 0
                ? new File(args[0])
                : defaultImageDirectory();
    }

    public static boolean resetProgress(File directory) {
        String pathHash = pathHash(directory);
        PROGRESS.remove("unlocked_" + pathHash);
        PROGRESS.remove("tutorial_completed_" + pathHash);
        PROGRESS.remove(autoplayCompletedKey(directory));
        PROGRESS.remove(devLevelOverrideKey(directory));
        PROGRESS.remove(campaignHintsUsedKey(directory));
        String answerPrefix = "answer_" + pathHash + "_";
        String completedPrefix = "completed_" + pathHash + "_";
        String playedPrefix = "played_" + pathHash + "_";
        try {
            for (String key : PROGRESS.keys()) {
                if (key.startsWith(answerPrefix)
                        || key.startsWith(completedPrefix)
                        || key.startsWith(playedPrefix)) {
                    PROGRESS.remove(key);
                }
            }
        } catch (BackingStoreException exception) {
            UI.showError(
                    "Could not read saved progress for reset: " + exception.getMessage(),
                    "Progress reset error");
            return false;
        }

        return flushProgress();
    }

    public static int getUnlockedLevelCount(List<File> levels) {
        if (levels.isEmpty()) {
            return 0;
        }

        File directory = getCampaignDirectory(levels.get(0));
        int devOverride = PROGRESS.getInt(devLevelOverrideKey(directory), 0);
        if (devOverride == 1) {
            return levels.size();
        }
        if (devOverride == -1) {
            return 0;
        }
        if (!isTutorialCompleted(directory)) {
            return 0;
        }
        if (PROGRESS.getBoolean(autoplayCompletedKey(directory), false)) {
            return levels.size();
        }

        int unlockedCount = 1;
        while (unlockedCount < levels.size()) {
            int previousLevelIndex = unlockedCount - 1;
            boolean previousLevelCompleted = PROGRESS.getBoolean(
                    completedLevelKey(directory, previousLevelIndex),
                    false)
                    || PROGRESS.getInt(
                            finaleAnswerKey(directory, previousLevelIndex),
                            -2) != -2;
            if (!previousLevelCompleted) {
                break;
            }
            unlockedCount++;
        }
        return unlockedCount;
    }

    public static int getNextCampaignLevelIndex(List<File> levels) {
        if (levels.isEmpty()) {
            return -1;
        }

        File directory = getCampaignDirectory(levels.get(0));
        int nextLevelIndex = -1;
        boolean hasProgress = false;
        for (int i = 0; i < levels.size(); i++) {
            boolean completed = PROGRESS.getBoolean(
                    completedLevelKey(directory, i),
                    false)
                    || PROGRESS.getInt(finaleAnswerKey(directory, i), -2) != -2;
            if (completed) {
                hasProgress = true;
            } else if (nextLevelIndex < 0) {
                nextLevelIndex = i;
            }
        }
        return hasProgress ? nextLevelIndex : -1;
    }

    public static int getCampaignCorrectAnswerCount(List<File> levels) {
        if (levels.isEmpty()) {
            return 0;
        }

        File directory = getCampaignDirectory(levels.get(0));
        int correctCount = 0;
        for (int i = 0; i < levels.size(); i++) {
            if (PROGRESS.getInt(finaleAnswerKey(directory, i), -2) == 1) {
                correctCount++;
            }
        }
        return correctCount;
    }

    public static int getCampaignUnansweredCount(List<File> levels) {
        if (levels.isEmpty()) {
            return 0;
        }

        File directory = getCampaignDirectory(levels.get(0));
        int unansweredCount = 0;
        for (int i = 0; i < levels.size(); i++) {
            if (PROGRESS.getInt(finaleAnswerKey(directory, i), -2) == -1) {
                unansweredCount++;
            }
        }
        return unansweredCount;
    }

    public static int getCampaignEndingIndex(List<File> levels) {
        if (getCampaignUnansweredCount(levels) >= 5) {
            return 3;
        }

        int correctCount = getCampaignCorrectAnswerCount(levels);
        return correctCount == levels.size()
                ? 0
                : correctCount == 0 ? 1 : 2;
    }

    public static List<File> getPlayedLevels(List<File> levels) {
        List<File> playedLevels = new ArrayList<>();
        if (levels.isEmpty()) {
            return playedLevels;
        }

        File directory = getCampaignDirectory(levels.get(0));
        for (int i = 0; i < levels.size(); i++) {
            File level = levels.get(i);
            boolean played = PROGRESS.getBoolean(playedKey(level), false)
                    || PROGRESS.getInt(finaleAnswerKey(directory, i), -2) != -2;
            if (played) {
                playedLevels.add(level);
            }
        }
        return playedLevels;
    }

    public static boolean isFinalLevelUnlocked(List<File> levels) {
        return !levels.isEmpty() && getUnlockedLevelCount(levels) == levels.size();
    }

    public static boolean[] getUnlockedFinales(List<File> levels) {
        boolean[] unlocked = new boolean[4];
        if (levels.isEmpty()) {
            return unlocked;
        }

        File directory = getCampaignDirectory(levels.get(0));
        if (!PROGRESS.getBoolean(autoplayCompletedKey(directory), false)) {
            return unlocked;
        }

        unlocked[getCampaignEndingIndex(levels)] = true;
        return unlocked;
    }

    public static boolean isTutorialCompleted(File directory) {
        return PROGRESS.getBoolean(tutorialProgressKey(directory), false);
    }

    public static boolean areAllLevelsUnlockedInDevMode(File directory) {
        return PROGRESS.getInt(devLevelOverrideKey(directory), 0) == 1;
    }

    public static boolean areAllLevelsLockedInDevMode(File directory) {
        return PROGRESS.getInt(devLevelOverrideKey(directory), 0) == -1;
    }

    public static boolean setDevLevelOverride(File directory, boolean unlockAll) {
        PROGRESS.putInt(devLevelOverrideKey(directory), unlockAll ? 1 : -1);
        return flushProgress();
    }

    public static void completeTutorial(File directory) {
        PROGRESS.putBoolean(tutorialProgressKey(directory), true);
        flushProgress();
    }

    public static void completeAutoplay(File directory) {
        PROGRESS.putBoolean(autoplayCompletedKey(directory), true);
        flushProgress();
    }

    public static boolean startNewCampaign(File directory) {
        PROGRESS.remove(campaignHintsUsedKey(directory));
        return flushProgress();
    }

    private static int getInitialHintCount(File media, boolean campaignHintBudget) {
        return campaignHintBudget ? getRemainingCampaignHints(media) : MAX_CAMPAIGN_HINTS;
    }

    private static IntSupplier createHintConsumer(
            File media,
            boolean campaignHintBudget) {
        if (campaignHintBudget) {
            return () -> useCampaignHint(media);
        }

        int[] hintsRemaining = {MAX_CAMPAIGN_HINTS};
        return () -> {
            if (hintsRemaining[0] > 0) {
                hintsRemaining[0]--;
            }
            return hintsRemaining[0];
        };
    }

    private static int getRemainingCampaignHints(File media) {
        File directory = getCampaignDirectory(media);
        int hintsUsed = PROGRESS.getInt(campaignHintsUsedKey(directory), 0);
        return Math.max(0, MAX_CAMPAIGN_HINTS - hintsUsed);
    }

    private static int useCampaignHint(File media) {
        File directory = getCampaignDirectory(media);
        String key = campaignHintsUsedKey(directory);
        int hintsUsed = PROGRESS.getInt(key, 0);
        if (hintsUsed >= MAX_CAMPAIGN_HINTS) {
            return 0;
        }

        PROGRESS.putInt(key, hintsUsed + 1);
        flushProgress();
        return MAX_CAMPAIGN_HINTS - hintsUsed - 1;
    }

    public static void recordCampaignAnswer(
            File media,
            int levelIndex,
            boolean answered,
            boolean answeredCorrectly) {
        File directory = getCampaignDirectory(media);
        int answerResult = answered ? (answeredCorrectly ? 1 : 0) : -1;
        String answerKey = finaleAnswerKey(directory, levelIndex);
        boolean alreadySolved = PROGRESS.getInt(answerKey, -2) == 1;
        if (!alreadySolved || answerResult == 1) {
            PROGRESS.putInt(answerKey, answerResult);
        }
        PROGRESS.putBoolean(completedLevelKey(directory, levelIndex), true);
        flushProgress();
        markPlayed(media);
    }

    public static Boolean getCorrectAnswer(File media) {
        if (media == null) {
            return null;
        }
        String filename = media.getName().toLowerCase(Locale.ROOT);
        String override = "answer_override_" + filename;
        Preferences answerPreferences = Preferences.userNodeForPackage(Gameloop.class);
        if (answerPreferences.getBoolean(override, false)
                && answerPreferences.get("answer_override_value_" + filename, "").equals("accept")) {
            return Boolean.TRUE;
        }
        if (answerPreferences.getBoolean(override, false)
                && answerPreferences.get("answer_override_value_" + filename, "").equals("reject")) {
            return Boolean.FALSE;
        }
        return CORRECT_ANSWERS.get(filename);
    }

    public static boolean setCorrectAnswer(File media, boolean accept) {
        if (media == null) {
            return false;
        }
        String filename = media.getName().toLowerCase(Locale.ROOT);
        Preferences answerPreferences = Preferences.userNodeForPackage(Gameloop.class);
        answerPreferences.putBoolean("answer_override_" + filename, true);
        answerPreferences.put("answer_override_value_" + filename, accept ? "accept" : "reject");
        try {
            answerPreferences.flush();
            return true;
        } catch (BackingStoreException exception) {
            UI.showError(
                    "Could not save the answer for " + media.getName() + ": " + exception.getMessage(),
                    "Answer save error");
            return false;
        }
    }

    public static void game(File levelImage, int levelIndex, Runnable returnToLevels) {
        game(levelImage, levelIndex, returnToLevels, () -> Menu.show(new String[0]));
    }

    public static void game(
            File levelImage,
            int levelIndex,
            Runnable returnToLevels,
            Runnable returnToMenu) {
        launchLevel(
                levelImage,
                levelIndex,
                returnToLevels,
                returnToLevels,
                returnToMenu,
                true,
                false,
                "Back to Levels",
                correctCount -> { },
                () -> game(levelImage, levelIndex, returnToLevels, returnToMenu),
                false);
    }

    public static void replayPlayedLevel(
            File levelImage,
            int levelIndex,
            Runnable returnToLevels,
            Runnable returnToMenu) {
        launchLevel(
                levelImage,
                levelIndex,
                returnToLevels,
                returnToLevels,
                returnToMenu,
                false,
                true,
                "Back to Levels",
                correctCount -> { },
                () -> replayPlayedLevel(levelImage, levelIndex, returnToLevels, returnToMenu),
                false);
    }

    public static void autoplayLevel(
            File levelImage,
            int levelIndex,
            boolean lastLevel,
            IntConsumer scoreAction,
            Runnable restartAction,
            Runnable continueAction,
            Runnable returnToLevelMenu,
            Runnable returnToMenu) {
        launchLevel(
                levelImage,
                levelIndex,
                continueAction,
                returnToLevelMenu,
                returnToMenu,
                false,
                false,
                lastLevel ? "View Campaign Ending" : "Continue to Next Level",
                scoreAction,
                restartAction,
                true);
    }

    private static void launchLevel(
            File levelImage,
            int levelIndex,
            Runnable returnToLevels,
            Runnable returnToLevelMenu,
            Runnable returnToMenu,
            boolean requireUnlocked,
            boolean requirePlayed,
            String resultsButtonText,
            IntConsumer scoreAction,
            Runnable restartAction,
            boolean campaignHintBudget) {
        UI.launch(() -> {
            if (!levelImage.isFile()) {
                UI.showError("The selected level image could not be found.", "Level error");
                return;
            }

            if (levelIndex < 0) {
                UI.showError("The selected level index is invalid.", "Level error");
                return;
            }

            File directory = getCampaignDirectory(levelImage);
            List<File> levels = getCampaignLevels(directory);
            int selectedIndex = -1;
            for (int i = 0; i < levels.size(); i++) {
                if (levels.get(i).getAbsoluteFile().equals(levelImage.getAbsoluteFile())) {
                    selectedIndex = i;
                    break;
                }
            }
            if (selectedIndex != levelIndex) {
                UI.showError("The selected level does not match its level index.", "Level error");
                return;
            }

            if (requirePlayed && !getPlayedLevels(levels).contains(levels.get(selectedIndex))) {
                UI.showError("This level has not been played yet.", "Level history error");
                return;
            }

            if (requireUnlocked
                    && !isTutorialCompleted(directory)
                    && !areAllLevelsUnlockedInDevMode(directory)) {
                UI.showMessage("Complete the tutorial before entering a level.", "Level locked");
                return;
            }

            if (requireUnlocked) {
                int unlockedCount = getUnlockedLevelCount(levels);
                if (selectedIndex >= unlockedCount) {
                    if (unlockedCount == 0) {
                        UI.showMessage(
                                "All levels are locked. Unlock them in Dev Mode to continue.",
                                "Level locked");
                        return;
                    }
                    UI.showMessage(
                            "Finish the previous level before entering this one.",
                            "Level locked");
                    return;
                }
            }

            new Gameloop(
                    Collections.singletonList(levelImage),
                    levelIndex,
                    returnToLevels,
                    returnToLevelMenu,
                    returnToMenu,
                    resultsButtonText,
                    scoreAction,
                    restartAction,
                    campaignHintBudget);
        });
    }

    private static String tutorialProgressKey(File directory) {
        return "tutorial_completed_" + pathHash(directory);
    }

    private static String autoplayCompletedKey(File directory) {
        return "autoplay_completed_" + pathHash(directory);
    }

    private static String devLevelOverrideKey(File directory) {
        return "dev_level_override_" + pathHash(directory);
    }

    private static String campaignHintsUsedKey(File directory) {
        return "campaign_hints_used_" + pathHash(directory);
    }

    private static Map<String, String> loadDescriptions(File directory) {
        return loadMediaText(directory, "Description.txt", "Description file error");
    }

    public static String getDescription(File media) {
        String description = loadDescriptions(getCampaignDirectory(media)).getOrDefault(
                media.getName().toLowerCase(Locale.ROOT),
                "");
        return description.trim().isEmpty()
                ? "No description has been added for this media."
                : description;
    }

    private static Map<String, String> loadEndDescriptions(File directory) {
        return loadMediaText(directory, "End.txt", "End description file error");
    }

    public static String getEndDescription(File media) {
        return loadEndDescriptions(getCampaignDirectory(media)).getOrDefault(
                media.getName().toLowerCase(Locale.ROOT),
                "");
    }

    private static Map<String, String> loadMediaText(
            File directory,
            String textFileName,
            String errorTitle) {
        Map<String, String> mediaText = new HashMap<>();
        File assetsDirectory = directory.getAbsoluteFile().getParentFile();
        File textFile = new File(
                new File(assetsDirectory, "Text"),
                textFileName);
        if (!textFile.exists()) {
            return mediaText;
        }
        if (!textFile.isFile()) {
            UI.showError(
                    textFile.getAbsolutePath() + " is not a file.",
                    errorTitle);
            return mediaText;
        }

        try {
            List<String> lines = Files.readAllLines(
                    textFile.toPath(),
                    StandardCharsets.UTF_8);
            String mediaName = null;
            StringBuilder text = new StringBuilder();
            for (String line : lines) {
                String header = line.trim();
                if (header.startsWith("[") && header.endsWith("]") && header.length() > 2) {
                    if (mediaName != null) {
                        mediaText.put(mediaName, text.toString().trim());
                    }
                    mediaName = header.substring(1, header.length() - 1).toLowerCase(Locale.ROOT);
                    text.setLength(0);
                } else if (mediaName != null) {
                    if (text.length() > 0) {
                        text.append('\n');
                    }
                    text.append(line);
                }
            }
            if (mediaName != null) {
                mediaText.put(mediaName, text.toString().trim());
            }
        } catch (IOException exception) {
            UI.showError(
                    "Could not read " + textFile.getAbsolutePath() + ": "
                            + exception.getMessage(),
                    errorTitle);
        }
        return mediaText;
    }

    private static String finaleAnswerKey(File directory, int levelIndex) {
        return "answer_" + pathHash(directory) + "_" + levelIndex;
    }

    private static String completedLevelKey(File directory, int levelIndex) {
        return "completed_" + pathHash(directory) + "_" + levelIndex;
    }

    private static String playedKey(File media) {
        File directory = media.getAbsoluteFile().getParentFile();
        String mediaNameHash = Integer.toHexString(
                media.getName().toLowerCase(Locale.ROOT).hashCode());
        return "played_" + pathHash(directory) + "_" + mediaNameHash;
    }

    private static String pathHash(File directory) {
        String normalizedPath = directory.getAbsolutePath().toLowerCase(Locale.ROOT);
        return Integer.toHexString(normalizedPath.hashCode());
    }

    private void saveLevelResult(
            boolean answered,
            boolean answerKnown,
            boolean answeredCorrectly) {
        if (levelIndex < 0) {
            return;
        }

        File directory = getCampaignDirectory(images.get(0));
        String answerKey = finaleAnswerKey(directory, levelIndex);
        int answerResult = answered && answerKnown ? (answeredCorrectly ? 1 : 0) : -1;
        boolean alreadySolved = PROGRESS.getInt(answerKey, -2) == 1;
        if (!alreadySolved || answerResult == 1) {
            PROGRESS.putInt(answerKey, answerResult);
        }
        PROGRESS.putBoolean(completedLevelKey(directory, levelIndex), true);
        flushProgress();
    }

    private static boolean flushProgress() {
        try {
            PROGRESS.flush();
            return true;
        } catch (BackingStoreException exception) {
            UI.showError(
                    "Your progress could not be saved: " + exception.getMessage(),
                    "Progress save error");
            return false;
        }
    }
    
    private static File defaultImageDirectory() {
        File assetsPicsFolder = new File("Assets", "Pics");
        return assetsPicsFolder.isDirectory()
                ? assetsPicsFolder
                : new File("ASCEND", "Assets" + File.separator + "Pics");
    }

    private static List<File> findImages(File directory) {
        if (!directory.isDirectory()) {
            UI.showError("The provided path is not a folder.", "Invalid folder");
            return new ArrayList<>();
        }

        File[] files = listMediaFiles(directory, false);
        if (files == null) {
            UI.showError("Could not read the selected folder.", "Folder error");
            return new ArrayList<>();
        }
        if (files.length == 0) {
            UI.showMessage("No supported images were found in that folder.", "No images found");
            return new ArrayList<>();
        }

        Arrays.sort(files, (first, second) -> first.getName().compareToIgnoreCase(second.getName()));
        List<File> keyedImages = new ArrayList<>();
        for (File file : files) {
            if (getCorrectAnswer(file) != null) {
                keyedImages.add(file);
            }
        }
        if (keyedImages.isEmpty()) {
            UI.showMessage(
                    "No images with answer keys were found in that folder.",
                    "No answer-key images found");
        }
        return keyedImages;
    }

    private static File[] listMediaFiles(File directory, boolean audio) {
        if (!directory.isDirectory()) {
            return new File[0];
        }

        return directory.listFiles(file -> {
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (!file.isFile()) {
                return false;
            }
            return audio
                    ? name.endsWith(".mp3")
                    : name.endsWith(".png")
                            || name.endsWith(".jpg")
                            || name.endsWith(".jpeg")
                            || name.endsWith(".gif")
                            || name.endsWith(".bmp");
        });
    }

    private void showCurrentImage() {
        int totalImages = levelIndex >= 0
                ? getCampaignLevels(getCampaignDirectory(images.get(0))).size()
                : images.size();
        while (currentImage < images.size()) {
            int imageNumber = levelIndex >= 0 ? levelIndex + 1 : currentImage + 1;
            if (ui.showImage(
                    images.get(currentImage),
                    imageNumber,
                    totalImages,
                    getHintForCurrentImage(),
                    triesRemaining,
                    MAX_TRIES - triesRemaining,
                    blurredImages[currentImage])) {
                markPlayed(images.get(currentImage));
                return;
            }
            currentImage++;
            triesRemaining = MAX_TRIES;
        }
        showResults();
    }

    private static void markPlayed(File media) {
        String key = playedKey(media);
        if (!PROGRESS.getBoolean(key, false)) {
            PROGRESS.putBoolean(key, true);
            flushProgress();
        }
    }

    private String getHintForCurrentImage() {
        String description = descriptions.getOrDefault(
                images.get(currentImage).getName().toLowerCase(Locale.ROOT),
                "");
        return description.trim().isEmpty()
                ? "No description has been added for this media."
                : description;
    }

    private void recordDecision(boolean approved) {
        boolean correct = answerKnown[currentImage]
                && approved == correctAnswers[currentImage];
        if (!correct && triesRemaining > 1) {
            triesRemaining--;
            showCurrentImage();
            return;
        }

        decisions[currentImage] = approved;
        reviewed[currentImage] = true;
        saveLevelResult(true, answerKnown[currentImage], correct);
        if (correct) {
            correctCount++;
        }
        currentImage++;
        triesRemaining = MAX_TRIES;
        showCurrentImage();
    }

    private void recordTimeout() {
        if (triesRemaining > 1) {
            triesRemaining--;
            showCurrentImage();
            return;
        }

        saveLevelResult(false, false, false);
        currentImage++;
        triesRemaining = MAX_TRIES;
        showCurrentImage();
    }

    private void showResults() {
        int scoredCount = 0;
        int skippedCount = 0;
        int unscoredCount = 0;
        List<String> endNotes = new ArrayList<>();
        for (int i = 0; i < decisions.length; i++) {
            File image = images.get(i);
            String endDescription = endDescriptions.get(
                    image.getName().toLowerCase(Locale.ROOT));
            String resultMarker = !reviewed[i] || !answerKnown[i]
                    ? "[[SKIPPED]]"
                    : decisions[i] == correctAnswers[i]
                            ? "[[CORRECT]]"
                            : "[[WRONG]]";
            File revealImage = findMatchingRealImage(image);
            if (revealImage == null
                    && numberedImage(image, "REAL") != null
                    && findMatchingAiImage(image) == null) {
                revealImage = image;
            }
            if (revealImage == null) {
                revealImage = image;
            }
            String note = endDescription == null || endDescription.isEmpty()
                    ? "No end note is available for " + image.getName() + "."
                    : endDescription;
            endNotes.add(resultMarker + "[[REVEAL]]" + revealImage.getAbsolutePath()
                    + "\n" + note);
            if (!reviewed[i]) {
                skippedCount++;
            } else if (answerKnown[i]) {
                scoredCount++;
            } else {
                unscoredCount++;
            }
        }

        int campaignCorrectCount = correctCount;
        int campaignTotalLevels = 0;
        int campaignSkippedCount = skippedCount;
        if (levelIndex >= 0) {
            List<File> campaignLevels = getCampaignLevels(
                    getCampaignDirectory(images.get(0)));
            campaignCorrectCount = getCampaignCorrectAnswerCount(campaignLevels);
            campaignTotalLevels = campaignLevels.size();
            campaignSkippedCount = getCampaignUnansweredCount(campaignLevels);
        }

        ui.showResults(
                correctCount,
                scoredCount,
                skippedCount,
                unscoredCount,
                campaignCorrectCount,
                campaignSkippedCount,
                campaignTotalLevels,
                endNotes,
                returnToLevels,
                campaignHintBudget && campaignSkippedCount >= 5
                        ? "View Campaign Ending"
                        : resultsButtonText,
                campaignHintBudget);
        autoplayScoreAction.accept(correctCount);
    }

    private static File findMatchingRealImage(File image) {
        String number = numberedImage(image, "AI");
        if (number == null) {
            return null;
        }
        File directory = image.getAbsoluteFile().getParentFile();
        File[] matches = directory.listFiles(file ->
                file.isFile()
                        && number.equals(numberedImage(file, "REAL"))
                        && file.getName().toLowerCase(Locale.ROOT)
                                .matches(".*\\.(png|jpe?g|gif|bmp)"));
        return matches == null || matches.length == 0 ? null : matches[0];
    }

    private static File findMatchingAiImage(File image) {
        String number = numberedImage(image, "REAL");
        if (number == null) {
            return null;
        }
        File directory = image.getAbsoluteFile().getParentFile();
        File[] matches = directory.listFiles(file ->
                file.isFile()
                        && number.equals(numberedImage(file, "AI"))
                        && file.getName().toLowerCase(Locale.ROOT)
                                .matches(".*\\.(png|jpe?g|gif|bmp)"));
        return matches == null || matches.length == 0 ? null : matches[0];
    }
/*Answer assigner */
    private static String answerText(boolean approved) {
        return approved ? "Accept" : "Reject";
    }

    private static Map<String, Boolean> createAnswerKey() {
        Map<String, Boolean> answers = new HashMap<>();

        setAnswer(answers, "AI_1.png", false);
        setAnswer(answers, "AI_3.jpg", false);
        setAnswer(answers, "AI_4.jpg", false);
        setAnswer(answers, "AI_5.jpg", false);
        setAnswer(answers, "AI_6.jpg", false);
        setAnswer(answers, "AI_7.png", false);
        setAnswer(answers, "AI_8.png", false);
        setAnswer(answers, "AI_9.png", false);
        setAnswer(answers, "AI_10.png", false);
        setAnswer(answers, "REAL_11.jpg", true);
        setAnswer(answers, "REAL_12.png", true);
        setAnswer(answers, "REAL_13.jpg", true);
        setAnswer(answers, "AI_1.mp3", false);
        setAnswer(answers, "AI_2.mp3", false);
        setAnswer(answers, "AI_3.mp3", false);
        setAnswer(answers, "AI_4.mp3", false);
        setAnswer(answers, "AI_5.mp3", true);
        setAnswer(answers, "AI_6.mp3", false);
        






        return Collections.unmodifiableMap(answers);
    }

    private static void setAnswer(
            Map<String, Boolean> answers,
            String imageName,
            boolean approved) {
        answers.put(imageName.toLowerCase(Locale.ROOT), approved);
    }
}
