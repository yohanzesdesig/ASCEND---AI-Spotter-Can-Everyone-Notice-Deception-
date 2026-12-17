package ASCEND;

import java.io.File;
import java.util.List;

public class Menu {
    public static void show(String[] args) {
        String[] gameArgs = args.clone();
        File levelDirectory = Gameloop.getLevelDirectory(gameArgs);
        UI.launch(() -> {
            List<File> levels = Gameloop.getCampaignLevels(gameArgs);
            UI.showMenu(
                    () -> autoplayAll(gameArgs),
                    () -> continueCampaign(gameArgs, levels),
                    Gameloop.getNextCampaignLevelIndex(levels) >= 0,
                    () -> showLevelPicker(gameArgs, levels),
                    () -> UI.showDevMode(
                            levelDirectory,
                            () -> Gameloop.resetProgress(levelDirectory),
                            () -> show(gameArgs)),
                    () -> System.exit(0));
        });
    }

    private static void continueCampaign(String[] args, List<File> levels) {
        if (Gameloop.getCampaignUnansweredCount(levels) >= 5) {
            showCampaignEnding(
                    args,
                    levels,
                    Gameloop.getCampaignCorrectAnswerCount(levels));
            return;
        }

        int nextLevelIndex = Gameloop.getNextCampaignLevelIndex(levels);
        if (nextLevelIndex < 0) {
            show(args);
            return;
        }
        autoplayLevel(
                args,
                levels,
                nextLevelIndex,
                new int[] {Gameloop.getCampaignCorrectAnswerCount(levels)});
    }

    private static void autoplayAll(String[] args) {
        List<File> levels = Gameloop.getCampaignLevels(args);
        if (levels.isEmpty()) {
            showLevelPicker(args, levels);
            return;
        }
        if (!Gameloop.startNewCampaign(Gameloop.getLevelDirectory(args))) {
            show(args);
            return;
        }

        Runnable startCampaign = () -> {
            Gameloop.completeTutorial(Gameloop.getLevelDirectory(args));
            autoplayLevel(args, levels, 0, new int[1]);
        };
        UI.showOpeningVideo(
                () -> UI.showTutorial(startCampaign, () -> show(args)),
                startCampaign,
                () -> show(args));
    }

    private static void autoplayLevel(
            String[] args,
            List<File> levels,
            int levelIndex,
            int[] correctCount) {
        File level = levels.get(levelIndex);
        boolean lastLevel = levelIndex == levels.size() - 1;
        Runnable continueAction = () -> {
            if (lastLevel || Gameloop.getCampaignUnansweredCount(levels) >= 5) {
                showCampaignEnding(args, levels, correctCount[0]);
            } else {
                autoplayLevel(args, levels, levelIndex + 1, correctCount);
            }
        };
        if (isAudio(level)) {
            UI.autoplayMusicLevel(
                    level,
                    levelIndex,
                    levels.size(),
                    correct -> {
                        if (correct) {
                            correctCount[0]++;
                        }
                    },
                    () -> show(args),
                    continueAction,
                    lastLevel);
            return;
        }
        Gameloop.autoplayLevel(
                level,
                levelIndex,
                lastLevel,
                levelCorrectCount -> correctCount[0] += levelCorrectCount,
                () -> {
                    if (Gameloop.startNewCampaign(Gameloop.getLevelDirectory(args))) {
                        autoplayLevel(args, levels, 0, new int[1]);
                    } else {
                        show(args);
                    }
                },
                continueAction,
                () -> showLevelPicker(args, levels),
                () -> show(args));
    }

    private static void showCampaignEnding(
            String[] args,
            List<File> levels,
            int correctCount) {
        Gameloop.completeAutoplay(Gameloop.getLevelDirectory(args));
        UI.showAutoplayEnding(
                Gameloop.getCampaignEndingIndex(levels),
                correctCount,
                levels.size(),
                () -> showLevelPicker(args, levels));
    }

    private static void showLevelPicker(String[] args, List<File> levels) {
        if (levels.isEmpty()) {
            UI.showLevelPicker(
                    levels,
                    false,
                    () -> { },
                    new boolean[4],
                    (finaleIndex, finaleName) -> { },
                    (level, levelIndex) -> selectLevel(
                            args, levels, level, levelIndex),
                    () -> show(args));
            return;
        }

        File directory = Gameloop.getCampaignDirectory(levels.get(0));
        boolean tutorialCompleted = Gameloop.isTutorialCompleted(directory);
        UI.showLevelPicker(
                levels,
                tutorialCompleted,
                () -> UI.showTutorial(
                        () -> {
                            Gameloop.completeTutorial(directory);
                            showLevelPicker(args, levels);
                        },
                        () -> showLevelPicker(args, levels)),
                Gameloop.getUnlockedFinales(levels),
                (finaleIndex, finaleName) -> UI.showFinalLevel(
                        finaleName,
                        () -> showLevelPicker(args, levels)),
                (level, levelIndex) -> selectLevel(
                        args, levels, level, levelIndex),
                () -> show(args));
    }

    private static boolean isAudio(File level) {
        return level.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".mp3");
    }

    private static void selectLevel(
            String[] args,
            List<File> levels,
            File level,
            int levelIndex) {
        Runnable returnToLevels = () -> showLevelPicker(args, levels);
        if (isAudio(level)) {
            UI.showMusicGuessingLevel(
                    level,
                    levelIndex,
                    levels.size(),
                    () -> show(args),
                    returnToLevels);
        } else {
            Gameloop.game(
                    level,
                    levelIndex,
                    returnToLevels,
                    () -> show(args));
        }
    }

}
