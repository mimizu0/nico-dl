# リリース公開・署名鍵の共用手順（nico-dl）

## 1. GitHub リポジトリは Public にする必要がありますか？

**はい、Public を推奨します（必須に近い要件です）。**

- アプリ内の更新確認（`https://api.github.com/repos/<owner>/<repo>/releases/latest`）と APK の直リンクダウンロードは、端末内に GitHub トークンを埋め込まず認証なしで行うため、**Public リポジトリである必要があります**。
- Private リポジトリのままだと更新確認は `404` になり取得できません。
- 署名鍵（`.jks`）とパスワードは **絶対にリポジトリに含めず**、GitHub Actions Secrets とローカル環境のみで管理してください（`.gitignore` 済みです）。

---

## 2. 同じ署名鍵（Release Keystore）を作成して共用する

ローカルと GitHub Actions で **同じ `.jks` ファイル・同じエイリアス（`upload`）** を使えば、どちらでビルドした APK でもデータを消さずに上書きアップデートできます。

### (A) ローカルで 1 回だけ鍵を生成

`app/build.gradle.kts` の `release` 設定は以下を参照します：
- ファイルパス: 環境変数 `KEYSTORE_PATH`（未指定時はプロジェクト直下の `my-upload-key.jks`）
- エイリアス: `upload`
- パスワード: 環境変数 `STORE_PASSWORD` / `KEY_PASSWORD`

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -alias upload \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

> **重要**: `my-upload-key.jks` とパスワードは必ず安全なバックアップ（パスワードマネージャー等）に保管してください。紛失すると既存ユーザーへの上書き更新ができなくなります。

### (B) GitHub Actions Secrets に登録

`.jks` を Base64 文字列に変換します：

```bash
# Linux / macOS
base64 -w 0 my-upload-key.jks   # macOS の場合は: base64 -i my-upload-key.jks | tr -d '\n'
```

GitHub リポジトリの **Settings → Secrets and variables → Actions → New repository secret** に以下 3 つを登録します：

| Secret 名 | 値 |
| --- | --- |
| `KEYSTORE_BASE64` | 上記で生成した Base64 文字列 |
| `STORE_PASSWORD` | キーストアのパスワード |
| `KEY_PASSWORD` | `upload` 鍵のパスワード |

### (C) ローカル環境で同じ鍵を使ってビルドする

プロジェクト直下に `my-upload-key.jks` を置き（Git にはコミットされません）、環境変数を渡してビルドします：

```bash
export STORE_PASSWORD='your-store-password'
export KEY_PASSWORD='your-key-password'
# 別フォルダに置く場合のみ指定
# export KEYSTORE_PATH="$HOME/.android-keys/my-upload-key.jks"
# 更新確認用のリポジトリをローカルビルドにも埋め込む場合
# export GITHUB_REPOSITORY="mimizu0/nico-dl"

./gradlew :app:assembleRelease
```

---

## 3. リリースを公開する手順

1. `app/build.gradle.kts` の `versionCode` を +1 し、`versionName` を更新（例: `3` / `"3.0"` → `4` / `"3.1"`）。
2. コミットして `v` 始まりのタグを push：

```bash
git tag v3.1
git push origin main --tags
```

3. `.github/workflows/release.yml` が自動実行され、署名済み `nico-dl-<tag>.apk`（`arm64-v8a`・R8 最適化済み）と `.sha256` が **Draft（下書き）Release** および Actions Artifact として出力されます。
4. 実機で APK を確認して問題なければ、GitHub の Releases ページから該当 Draft を開いて **Publish release** を押すと公開され、アプリ内更新確認の対象になります（`workflow_dispatch` 実行時に `draft: false` を選べば即時公開も可能です）。
5. 通常のコミット（push）ごとには `.github/workflows/build.yml` が自動実行され、ユニットテストと署名済みリリース APK（Artifact 保存）が生成されます。
   - エミュレータ用など `x86_64` も含めたい場合は `./gradlew :app:assembleRelease -PabiFilters=arm64-v8a,x86_64` を指定できます。
   - Actions でビルドされた APK には `GITHUB_REPOSITORY`（`mimizu0/nico-dl` 等）が自動で埋め込まれます。

---

## 4. FFmpeg / aria2c プラグイン（APK 軽量化）

本体 APK には **Python・`yt-dlp` のみ**を同梱し、`FFmpeg` / `aria2c` は同梱から外しています（`arm64-v8a` リリース APK を大幅に軽量化）。

Android 10+（SELinux W^X）ではアプリ領域にダウンロードした実行バイナリを直接起動できないため、必要な場合のみ別 APK プラグインを導入して利用します：

| コンポーネント | 検出 Intent Action | 必要な `.so` ファイル名 |
| --- | --- | --- |
| FFmpeg | `com.nicodlp.plugin.FFMPEG` | `libffmpeg.so` |
| aria2c | `com.nicodlp.plugin.ARIA2C` | `libaria2c.so` |
| Python（任意差替） | `com.nicodlp.plugin.PYTHON` | `libpython.so` / `libpython3.so` |

- プラグイン APK を `mimizu0/nico-dl` の GitHub Releases に公開しておくと、アプリ内の **設定 → 全般 → FFmpeg / aria2c → 配布ページを開く** からブラウザで取得できます（Google Play 準拠のため `REQUEST_INSTALL_PACKAGES` は未使用）。
- 導入後は **設定 → 全般 → プラグインを再スキャン** で自動検出され、`yt-dlp` に `--ffmpeg-location` / `--downloader` として自動で渡されます。

