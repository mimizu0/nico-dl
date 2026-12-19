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
# export GITHUB_REPOSITORY="yourname/nico-dl"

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

3. `.github/workflows/release.yml` が自動実行され、署名済み `nico-dl-v4.1.apk` と `nico-dl-v4.1.apk.sha256` が GitHub Releases に公開されます。
4. Actions でビルドされた APK には `GITHUB_REPOSITORY`（`owner/repo`）が自動で埋め込まれるため、その APK を導入すれば以降はアプリ内更新確認が自動動作します（**設定 → 全般 → nico-dl アプリ → 歯車** から手動で変更することも可能です）。
5. 通常のコミット（push）や Pull Request ごとには `.github/workflows/build.yml` が自動実行され、ユニットテストとデバッグ APK のビルド・Artifact 保存が行われます。
