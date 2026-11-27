import shutil
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
destination = Path(sys.argv[1]).resolve()
if destination.exists() or destination == root or root in destination.parents:
    raise SystemExit('Choose a new directory outside the working project.')

files = [Path(name) for name in ('.gitignore LICENSE README.md gradlew gradlew.bat gradle.properties build.gradle.kts settings.gradle.kts app/build.gradle.kts core/build.gradle.kts android-store/build.gradle.kts app/src/main/AndroidManifest.xml android-store/src/main/AndroidManifest.xml docs/release-0.3.0.md docs/validation-0.3.0.md').split()]
groups = {
    'gradle': 'LICENSE-Gradle NOTICE-Gradle',
    'gradle/wrapper': 'gradle-wrapper.jar gradle-wrapper.properties',
    'tools': 'sign-edition.sh lower-edition.init.gradle verify-live-update.py export-public.py',
    'templates': 'REVIEWER.md questions.csv questions.json',
    'app/src/main/assets/licenses': 'Atkinson-OFL.txt SourceSerif-OFL.txt Edition-presets.txt',
    'app/src/main/res/drawable': 'launcher.xml notice.xml',
    'app/src/main/res/font': 'atkinson_regular.ttf source_serif.ttf',
    'app/src/main/res/raw': 'bell.ogg dailies.ogg folio.ogg pulse.ogg',
    'app/src/main/res/xml': 'data_rules.xml update_paths.xml',
    'app/src/main/kotlin/ph/tttbe/app': 'AlarmKeys.kt AlarmScreens.kt EditionScreens.kt EditionUpdates.kt MainActivity.kt Paper.kt PracticeApp.kt PracticeUi.kt StudyScreens.kt WakePlayback.kt',
    'app/src/androidTest/kotlin/ph/tttbe/app': 'AlarmEndurance.kt AlarmSafety.kt EditionProof.kt FirstEdition.kt PracticeIntegration.kt UpgradeSnapshot.kt ReleaseChecks.kt',
    'android-store/src/main/kotlin/ph/tttbe/storage': 'AndroidStore.kt SystemSafety.kt',
    'core/src/main/kotlin/ph/tttbe/review': 'Bank.kt Evidence.kt Import.kt Morning.kt Occurrences.kt Review.kt Storage.kt',
    'core/src/test/kotlin/ph/tttbe/review': 'ReviewTest.kt',
}
for directory, names in groups.items():
    files.extend(Path(directory) / name for name in names.split())
for path in files:
    source = root / path
    if source.resolve() != source or not source.is_file():
        raise SystemExit(f'Missing or redirected allowlist entry: {path}')
destination.mkdir(parents=True)
for path in sorted(files):
    target = destination / path
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(root / path, target)
    print(path)
