import 'package:android_package_installer/src/installer_platform.dart';

export 'package:android_package_installer/src/enums.dart';

class AndroidPackageInstaller {
  /// Installs apk file using Android Package Manager.
  /// Creates Package Installer session, then displays a dialog to confirm the installation.
  /// After installation process is completed, the session is closed.
  /// [apkFilePath] - the path to the apk package file. Example: /sdcard/Download/app.apk
  /// [gentleUpdateTimeout] - on Android 14+, wait up to this long for the app
  /// being updated to stop interacting with the user (playing or recording
  /// audio, visible, using the network) before committing. On timeout the
  /// session is abandoned. Ignored below Android 14.
  /// Returns session result code.
  static Future<int?> installApk({
    required String apkFilePath,
    Duration? gentleUpdateTimeout,
  }) {
    Future<int?> code = AndroidPackageInstallerPlatform.instance.installApk(
      apkFilePath,
      gentleUpdateTimeout: gentleUpdateTimeout,
    );
    return code;
  }
}
