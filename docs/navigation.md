# 画面ヘッダーと遷移

## 参照と採用

| 元実装 | 調査結果・採用 |
| --- | --- |
| ShutUp ui/ShutterApp.kt ScreenScaffold、ui/Type.kt | M3Eヘッダーの基準。surface背景、左の戻るIconButton、23sp/29sp・Medium・字間0・SansSerif、標準TopAppBarの配置・insets |
| ShutUp res/drawable/ic_arrow_back.xml | 24dp・autoMirroredの元ベクターをpyrite_ic_arrow_backへ移植。文字の「‹」を廃止 |
| Scheduler ui/components/AppSettingsComponents.kt AppSettingsScaffold | M3E設定も23sp/29sp・Medium・surfaceで一致。元実装は1行省略指定あり |
| Glyph ui/SettingsScreen.kt SettingsHeader | Nothingヘッダーの基準。titleLarge（代替書体で22sp/32sp・Normal）、下2dp、includeFontPadding=false |
| Glyph/Scheduler AboutScreen.kt | 各アプリのAboutはTopAppBarの既定タイトル。Pyriteでは共通ヘッダーを利用し、設定/Aboutのタイトル階層を揃える |
| Glyph 53e568c ui/VisualizerApp.kt screen_transition | 2026-10-20から標準。引数なしslide/fade、幅1/5、既定SizeTransformを採用。階層・画面ID・backはホストが管理 |
| ShutUpの旧tween遷移 / Scheduler SettingsScreen.kt | 標準遷移の基準から除外。旧Pyrite固定SHAを利用するアプリには影響しない |

NothingのNType/Ndotは同梱せず、未指定時はシステムSansSerifを使います。利用アプリからの指定は[PyriteFonts](fonts.md)で渡せます。Glyph Aboutの元ヘッダーには設定用の下2dp補正がありませんが、Pyriteの共通ヘッダーはGlyph設定の補正を両画面で使います。M3EはShutUp基準のため、Scheduler Aboutの既定タイトルより細く・小さくなります。独自に考案したタイトル書式ではありません。

PyriteScreenScaffoldとSettingsScreenの本文背景は、M3Eライトでは採用済みB配色のsurfaceContainerLow、それ以外ではsurfaceです。AboutScreenはM3Eライトで同じsurfaceContainerLow、M3Eダークでbackground、Nothingでsurfaceを使い、モザイクの切欠き色と揃えます。配色はPyriteThemeで管理します。[設計方針](design.md)を参照してください。

## 公開API

すべて `jp.linkserver.pyrite.screen` にあります。

- PyriteScreenScaffold：共通ヘッダーと公式Scaffoldのinsets。title・navigationIcon・actions・contentを受け取ります。
- PyriteBackButton：元の矢印と公式IconButton。onClick・翻訳済みcontentDescriptionを受け取ります。
- PyriteScreenTransition：画面遷移ホスト。targetState・direction・contentKey・stateHolder・content を受け取ります。予測型戻るを有効にする場合は backTarget と onBack を追加します。
- PyriteNavigationDirection：Forward / Backward。Forwardは右から入場、Backwardは左から入場する物理方向です。

SettingsScreenとAboutScreenも共通ヘッダーを使います。タイトル・アイコン等の内容slotは維持し、角丸・文字書式・余白・速度を自由指定する新APIは設けていません。

```kotlin
// 画面・戻る先の管理はアプリ側。appDirectionはアプリの階層を比較する関数です。
var destination by rememberSaveable { mutableStateOf("settings") }

PyriteScreenTransition(
    targetState = destination,
    direction = { initial, target -> appDirection(initial, target) }
) { screen ->
    when (screen) {
        "settings" -> SettingsScreen(title = "設定") {
            SettingsNavigationItem("About", onClick = { destination = "about" })
        }
        "about" -> AboutScreen(
            info = appInfo,
            overview = appOverview,
            links = appLinks,
            onLinkClick = { openUrl(it.url) },
            navigationIcon = {
                PyriteBackButton({ destination = "settings" }, backLabel)
            }
        )
    }
}
```

contentでは必ず渡されたscreenに応じて画面を描画してください。外側のdestinationだけを参照すると、退場中の画面まで次の画面へ置き換わります。これは[公式AnimatedContentの契約](https://developer.android.com/reference/kotlin/androidx/compose/animation/AnimatedContent.composable)と同じです。

## 遷移仕様

| 対象 | 旧Glyphと共通の仕様 |
| --- | --- |
| 横スライド | 画面幅の1/5。引数なしslideIn/OutHorizontallyのspring |
| 入場/退場fade | 引数なしfadeIn/fadeOutのspring。独自の時間・遅延を追加しない |
| spring | Compose既定のStiffnessMediumLow。1.7.2 / 1.12.0の公式ソースで既定値一致を確認 |
| 向き | Forwardは右から、Backwardは左から入場 |
| 境界・サイズ | 元のSurface→Box→AnimatedContentと既定SizeTransform(clip=true)。独自clipToBoundsとusing(null)を削除 |
| 画面状態 | 公式rememberSaveableStateHolder / SaveableStateProviderを維持 |


方向はAnimatedContentのinitialState / targetStateから呼び出し側が決めます。ライブラリには画面名や順位表を持ちません。横移動は元と同じ物理方向で、RTLでも自動反転はしません。戻る矢印自体はRTLで反転します。

contentKeyは保持する画面ごとに一意・安定、AndroidのBundleへ保存できる型にします。AnimatedContentと状態保存で同じキーを使い、連続したA→B→Aでも同じ画面を重複Providerとして扱わないようにします。data class等を使う場合は保存可能なIDをcontentKeyで返してください。設定値の永続保存やViewModel保持の仕組みではありません。

画面の破棄に合わせて保存状態を消す必要がある場合だけ、stateHolderを外部へ出してremoveState(key)を呼びます。表示中の画面や同じキーを別ホストで共有しないでください。

予測型戻るでは、画面階層の先頭に戻ったときに `isRoot = true` を渡すと不要な画像を手放せます。
未保存の確認やドロワーを優先するときは `backTarget = null`、`isRoot = false` にします。
同じ領域の遷移は1つのホストにまとめ、経路別の通常モーションは `transitionSpec` で選べます。
独立した階層が必要な場合、画像の所有権はホストごとに分かれ、[メモリ予算](predictive-back.md#画像の寿命とメモリ予算)は共通です。

## カタログ

設定→About→「導入方法」→ビルド情報の詳細を移動できます。詳細にはローカルな表示設定と縦スクロールがあります。カテゴリ一覧→各カテゴリ、階層設定の一覧→詳細も同じホストを使います。

アプリ側のCatalogPageが階層の順位と表示内容を持ち、Aboutを開いた元画面と戻る先を保持します。階層設定の共有値はカタログroot、画面固有値とスクロールは各画面のrememberSaveableで保持します。カタログは単一ホストに `backTarget` と `onBack` を渡し、ルートの設定画面ではシステムに委ねます。[予測型戻るの導入例と制約](predictive-back.md)を参照してください。

旧Glyph 53e568cのtransitionSpecとレイアウトを抽出したfixtureを同じCompose版・テーマ・サイズで描画して比較します。旧ShutUp参照fixtureもAndroidTest内に保持します。実行方法は[検証ガイド](verification-guide.md)を参照してください。

Activity再生成時はWindow初期化と初回Insets配信の順序に注意します。ライブラリは公式ScaffoldのInsetsと標準の状態保存を使用し、Window操作は利用側Activityの責務です。原因と対策は[スクロール復元](scroll-restoration-guide.md)を参照してください。

固定300ms tweenを使う旧版からの更新時は[カードと標準遷移](details-cards-and-motion.md)の注意点を確認してください。
