# 検証ガイド

JDK 21とAndroid SDK Platform 37を用意します。SDKは未追跡の`local.properties`または`ANDROID_HOME`で指定してください。ビルド要件は[README](../README.md#ビルド要件)を参照してください。

## ビルド・Unit Test・Lint

リポジトリのルートで実行します。

```powershell
.\gradlew.bat :pyrite:assembleRelease :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat :pyrite:testDebugUnitTest :app:testDebugUnitTest :pyrite:lintRelease :app:lintDebug
```

レポートは各モジュールの`build/reports/`、APK・AARは`build/outputs/`へ出力されます。

## UI・回帰テスト

API 26以上のエミュレーターまたは端末を接続し、起動が安定してから実行します。接続先が複数ある場合は`ANDROID_SERIAL`で対象を指定してください。

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
# 配色と元コードとの比較に絞る場合
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=jp.linkserver.projectpyrite.SourceParityTest'
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=jp.linkserver.projectpyrite.M3SurfaceColorsTest'
```

| テスト | 主な確認内容 |
| --- | --- |
| `SourceParityTest` | AndroidTest内の元Composableと同条件で描画し、About・設定行の寸法と配置を比較 |
| `M3SurfaceColorsTest` | M3EライトのB配色、Dynamic Color ON/OFF、Nothing・ダークの配色 |
| `FontsUiTest` | フォント未指定と空指定の一致、title/accent/bodyの役割分離、任意FontFamily |
| `CatalogFlowTest` / `NavigationUiTest` | 遷移フレームの参照比較、戻る・往復・連続遷移、テーマ変更、Activity再生成後の値とスクロール位置 |
| `MasterSwitchTest` | ON/OFFで背景色を維持、下位の無効化と値保持、操作対象とcallback回数 |
| その他の部品・設定テスト | 行・カード・Slider・ダイアログの操作、無効状態、確定・取消、semantics |

比較用ソースは`app/src/androidTest/.../reference/`にあります。保存済みPNGを正解画像として読み込まず、その場で参照側と製品側を描画します。M3Eライトでは採用済みB配色を参照側にも適用します。参照比較の範囲は[source-port.md](source-port.md)を参照してください。

テスト結果は`app/build/reports/androidTests/connected/`に出力されます。画像はAPI 29以上では端末の`Pictures/PyriteVerification`、API 26–28ではアプリの外部ファイル領域の`screenshots`に保存します。収集した画像・測定JSON・ログはローカルの`build/verification/`などへ置き、Gitには追加しません。`docs/reviews/`はテスト入力に使いません。

## Maven・JitPack Consumer

```powershell
# ローカルMaven発行、独立consumer、発行AARを使うカタログ
.\scripts/verify-published.ps1
# JitPack座標でのローカル発行と、POMのみを使う独立consumer
.\scripts/verify-jitpack.ps1
# 公開済みの固定SHAを実際に取得する場合
.\scripts/verify-jitpack.ps1 -Revision '<commit-sha>'
```

最後のコマンドには必要APIを含む公開済みSHAを指定します。ローカル検証だけではJitPackサーバーでの成功を確認したことにはなりません。[配布ガイド](distribution.md)に発行構成とConsumerの詳細があります。

公開物を変更する場合は、AAR内の`classes.jar`の`META-INF/pyrite/`に`LICENSE`、`LICENSE-AOSP.txt`、`NOTICE.md`が入り、sources JARにAndroidTestの比較用ソースや専有フォントが混入しないことも確認してください。

## 予測型戻るの比較

`BackMotionTest` は矩形と時間・速度の計算を、`PredictiveScreenTest` は API 34 以上で
OnBackPressedDispatcher にイベントを注入してキー、キャンセル、親画面の描画と副作用を確認します。
OS の比較にはアプリの debug APK をインストールし、ジェスチャーナビゲーションを有効にします。
次のコマンドを一つずつ実行し、緑の画面をタップして青の画面を開きます。

```sh
adb shell am start -S -n jp.linkserver.projectpyrite/.BackComparisonActivity --ez system true
adb shell am start -S -n jp.linkserver.projectpyrite/.BackComparisonActivity --ez system false
```

true は2つの Activity、false は同一 Activity 内の Pyrite です。
両端から同じ高さ・距離で止め、`adb exec-out screencap -p` で取得したフレームの青い領域、白枠、暗幕越しの緑、角とバーを比較します。
端の矢印と時刻表示を避けた走査線で測ります。指を上下に動かす場合、引き返す場合、短いフリングとゆっくり離す場合も確認します。
OS から両方式の内部進捗を同時には取得できません。指の座標が同じでも、入力の配信時刻や開始判定で差が生じます。
[移植の範囲と制約](predictive-back.md)

### バージョン別の回帰確認

以下は Pyrite カタログのエミュレーターでの確認範囲です。API 34 以上の進捗は
Dispatcher で注入しました。プレビュー版での結果は正式版を保証しません。

| API / Build ID | 確認内容 |
| --- | --- |
| 33 TE1A.220922.010 | 進捗なしの戻ると復元 2 件成功 |
| 34 UPB4.230623.005（プレビュー） | 予測型戻ると操作途中の再生成 6 件成功 |
| 35 AE3A.240806.036 | 予測型戻る、再生成、連続入力 7 件成功 |
| 36 BP22.250325.006（プレビュー） | EDGE_NONE を含む予測型戻ると連続入力 6 件成功 |
| 37 CE2A.260420.051.A3 | 720×1280・240dpi で全 56 件成功。倍率 0 でも確定・キャンセルを別途確認 |

### Android 17 での確認範囲

API 37 の AOSP イメージ（CE2A.260420.051.A3、1080×2400、420dpi、ライト）で
`adb shell input motionevent` から OS にタッチを送り、両方式をキャプチャしました。
各端から 80px 移動し、右端では 81、82px の移動も挟んで開始位置をそろえました。
次の表は、静止後の青の単色部分を y=768 と x=648 の走査線で測った範囲です（端を含む、単位 px）。

| 端からの移動量 | 左からの X 範囲（両方式） | 右からの X 範囲（両方式） | Y 範囲 |
| --- | --- | --- | --- |
| 180 | 49–1071 | 28–1051 | 63–2336（右のシステム側だけ下端 2337） |
| 360 | 98–1064 | 57–1022 | 125–2274 |
| 620、下へ 300 | 127–1060 | 73–1006 | 223–2299 |

暗幕越しの緑は両方式とも #007940、露出した背景は #C8C8C8 です。境界の混色には差がありました。
開始付近の入力が粗い右端の試行では、360px 時点の上端がシステム 125px、Pyrite 99px でした。
WindowOnBackInvokedDispatcher はアプリ側で進捗を生成する場合に初回の移動で開始位置を更新し得ます。
引き返して離した後は両方式で青、確定後は緑の全画面に戻ることを確認しました。

高速入力では両方式を別々に起動し、`adb shell input swipe 1 1200 900 1200 170` を実行して
540×1200 で録画しました。録画中の y=384 の走査線で、退場面の青の左端はフェード前に
システムで約 66px、Pyrite で約 56px まで移動しました。Pyrite は同じ位置にとどまるフレームもありました。
入力配信と描画の負荷を分離できていないため、反動の量や実時間の一致は未確認です。
この結果は指定ソースのビルド CP4A.261205.010 やアニメーション全フレームでの一致を示すものではありません。

## 画像保持とフレーム時間の比較

1. 比較する両方の APK でビルド種別、端末、画面サイズ、密度、テーマ、ナビゲーション方式、アニメーション倍率をそろえます。
   ローカル AAR は `:pyrite:publishReleasePublicationToPyriteLocalRepository` で作り、利用アプリの
   `debugRuntimeClasspath` に解決された AAR が最新のものと同じ SHA-256 であることを確認します。
2. ウォームアップ後に `adb shell dumpsys gfxinfo <package> reset` を実行し、4階層の前進、進捗の反転・取消・確定、
   ルート復帰、短い間隔での連続遷移を複数回繰り返します。最後に4階層目から停止、復帰、再生成を確認します。
   端末のジェスチャーと Dispatcher によるイベント注入は別々に記録してください。
3. ルート、深い階層、停止後、復帰後に `adb shell dumpsys meminfo <package>` で Graphics と TOTAL PSS を確認します。
   テストビルドで PreviewCache の count と bytes を記録すると参照の変化を追えます。
   予約中の容量は bytes に含みます。Graphics に0と出る仮想端末では GPU メモリの差を判定できません。
4. `adb shell dumpsys gfxinfo <package> framestats` のフレーム数、ジャンク数、p50・p90・p95・p99 を比較します。
   Perfetto の gfx と view を有効にし、テスト時だけ Trace で `toImageBitmap()`、録画、暗幕描画を囲みます。
   画像化区間、同じ UI スレッドでそれを含む Choreographer#doFrame、RenderThread の DrawFrame を分けて集計します。
   Compose の再実行は対象範囲に置いた SideEffect で数え、初回実行を含むか明記します。GPU の完了時刻とは区別してください。
5. `PreviewCacheTest` で共有予算と予約失効、`PreviewLifecycleTest` で停止・復帰、テーマ変更、メモリ通知、
   即時遷移の画素を確認します。ルート復帰では保持0枚、停止では各ホスト最大1枚、UI 非表示ではプロセス内最大1枚、
   バックグラウンドのメモリ通知後は使用中の画像を除いて0枚が目安です。

ログ、トレース、比較画像は Git 管理外の `build/verification/` に保存します。

### 予測型戻るの回帰測定

画面ごとに 18 行のテキストを表示する専用 Debug APK に、初期実装、共有キャッシュ導入版、
退場面の変形レイヤーを固定した版を同居させ、同じ計測点を置きました。
Android 17（CQ2A.260522.002-CP2A.260605.016）、1224×2720、480dpi、倍率 1 の実機で
3 版を順にウォームアップした後、各版を 2 回ずつ、順番を変えて 3 ブロック測定しました。
60Hz を要求しましたが、操作中には 120Hz に切り替わります。戻る入力は Dispatcher に注入しています。
上の AOSP イメージでのタッチ比較とは測定条件が異なります。

| 指標（時間は ms） | 初期実装 | 共有キャッシュ導入版 | レイヤー固定版 |
| --- | ---: | ---: | ---: |
| 4 階層目 / 停止後の画像容量（MiB） | 50.80 / 50.80 | 38.10 / 12.70 | 38.10 / 12.70 |
| 前進初動の UI 中央値 | 48.12 | 53.40 | 53.56 |
| 画像化の中央値 | 11.34 | 11.86 | 14.61 |
| プレビュー開始 / 取消復帰の UI 中央値 | 8.03 / 7.61 | 12.15 / 10.25 | 6.40 / 6.53 |
| 全操作のフレーム時間 p95 / p99 | 30.59 / 57.91 | 32.05 / 55.78 | 29.98 / 58.27 |
| App Deadline Missed | 5.54% | 5.62% | 5.23% |

前進初動は各セット冒頭の 4 遷移で新しい本文を構成した `Choreographer#doFrame`（各版 24 件）、
開始と取消復帰はそれぞれ最初と最後の UI フレームです。全操作には連続遷移、停止・復帰、意図的な
画像ミスも含め、`FrameMetrics.TOTAL_DURATION` を集計しました。期限超過は Perfetto の
FrameTimeline でアプリの実測と予測をトークンで対応付け、App Deadline Missed を数えました。
画面の更新周期を超えたフレームを一律にジャンクとする方法とは分母も判定も異なります。

開始と取消の負荷、p95 は下がりました。前進初動と p99 の短縮は確認できませんでした。
各版で最も遅い 25 フレームは、通常前進、停止前の前進、連続遷移に集中しました。
同じ 6 セットで暗幕描画は 579 → 181 → 180 回、録画は 84 → 96 → 84 回でした。
増えた 12 回は取消直後と復帰後の取消直後に発生し、前進初動の中では録画を実行していません。
画像化中に GPU 完了待ちが 5ms を超えたのは各版 12、12、14 件で、同じ版でも待ち時間が変動します。
比較時は GPU 待ちと重なる UI の待機時間を二重に加算せず、通常前進、連続遷移、ウォームアップを分けてください。
画像の鮮度を保つため、録画済みの子ノードが更新・破棄され得る次フレームへの画像化の延期は行いません。

上記の API 37 AOSP イメージでもう一度、左右各 3 姿勢を比較したところ、
変形レイヤー固定後も青の単色部分の端の差は最大 1px で、暗幕と背景の単色部分は一致しました。
高速スワイプの動画 3 組では、退場面が青を保っている間の左端の最大位置が試行ごとに変わりました。
静止姿勢の結果から、フリングや確定中のフレーム単位の一致は判断できません。

## 手動確認

[カタログの確認手順](catalog.md#状態と検証手順)に沿って、明暗・M3E/Nothing・Dynamic Color、狭幅・長文・文字拡大、戻る操作と再生成を確認します。実端末のTalkBack、OSの文字・表示サイズ、プロセス終了からの復帰は自動UIテストと別に確認してください。利用アプリの権限・保存・サービス・更新処理は各アプリ側で回帰確認します。
