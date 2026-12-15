# 公開API（0.1 開発版）

## 予測型戻る

`PyriteScreenTransition<T : Any>` に既存シグネチャを残してオーバーロードを追加しました。
引数順は `targetState, direction, backTarget: T?, onBack: () -> Unit, modifier, contentKey, stateHolder, transitionSpec, content` です。
`transitionSpec: (AnimatedContentTransitionScope<T>.() -> ContentTransform)? = null` で通常時の遷移だけを指定できます。
一部の経路だけを上書きする場合、ほかの経路には `jp.linkserver.pyrite.screen.defaultScreenMotion(direction)` を
`AnimatedContentTransitionScope<T>` の拡張関数として使えます。

画像の保持を制御するオーバーロードは、上記の `onBack` の直後に `isRoot: Boolean` と
`recordingEnabled: Boolean = true` を受け取ります。ルートでのみ `isRoot = true` にします。
親にならない画面では録画を省略できます。どちらも Back の有効条件や保存キーを変更しません。
[使用例・保存キー・イベントの優先順位](predictive-back.md)

フォント指定は[PyriteFonts](fonts.md)を参照してください。既存のPyriteThemeシグネチャは維持し、任意のFontFamilyを受け取るオーバーロードを追加しています。

0.1開発版で整理したAPIと現在の利用方法を以下にまとめます。パッケージ別の全一覧は[README](../README.md#公開api)、操作例は[カタログ](catalog.md)を参照してください。

## 削除・統合したAPI

| 削除したAPI | 現在の指定方法 |
| --- | --- |
| SettingsSwitchNavigationItem | SettingsSplitSwitchItem。実体を改名し、委譲用の別名を削除 |
| AboutInfo.details | AboutOverviewContent(channel, build, version, attribution)。省略する情報はnull |
| AboutDetail.key | AboutDetail(label, value)。位置はOverviewContentのプロパティ名で明示 |
| 順序付きdetailsを受けるAboutScreen | overviewを明示する単一のAboutScreen |
| AboutOverview | AboutOverviewMosaic(info, overview, …) |
| overviewなしのAboutOverviewMosaic / onDetailClick | overviewを明示し、onChannelClick / onVersionClickを指定 |
| PyriteTheme.colorScheme / typography / shapes / nothingFontFamily | Pyrite標準値。style / darkTheme / dynamicColorのみを指定 |
| 通常Material 3の独立スタイル | Material3ExpressiveまたはNothing（独立スタイル廃止は前回実施済み） |

detailsの位置から意味を推測する内部adapter、4件目以降を自動描画する互換経路も削除しました。追加情報はAboutScreenのcontentへ明示します。描画補助SourceCardはprivate、設定カードで共有するRowSurfaceはinternal、共有のグループ位置・寸法・テーマ資源はinternalです。未使用の寸法定数を削除し、連結角丸と説明文の文字設定の重複を整理しました。

## 残したAPIと役割

| API | 維持する理由 |
| --- | --- |
| SettingsActionItem / SwitchItem / RadioItemのsummary版とsupportingContent版 | 短い説明文字列と、複数の補足情報を持つ内容の違い。互換用の別名ではない |
| SettingsSwitchItem / MasterSwitch / SplitSwitchItem | 通常の単一操作、画面全体のマスター、独立した遷移＋切替の3種類 |
| SettingsRadioItem / RadioGroupItem / ChoiceDialog | 1行の選択、カード内の複数候補、確定・取消を伴う下書き選択 |
| SettingsInfoItem / StatusItem | 静的情報と、進行状況・Polite通知を持つ状態表示 |
| SettingsInfoCard / ActionCard | 説明・補足contentと進行中の設定操作。About専用の連結・更新レイアウトとは役割が異なる |
| AboutScreen / AboutOverviewMosaic | 専用Scaffold付き画面と、既存画面に埋め込む単体モザイク |
| AboutInfo.version / AboutOverviewContent.version | 上段のホスト整形済みリリース文字列と、下段のラベル付き短縮版情報 |
| AboutLink / AboutAction | URL付き資料リンクと、URLを必要としない汎用操作。URLを開く処理もホストが担当 |
| AboutScreen.content / icon / navigationIconなどのslot | 追加情報・アプリアイコン・画面遷移のための実用的な内容入力 |
| SettingsScreen.scrollState / maxContentWidth / Modifier | スクロール位置の外部管理と、埋め込み先の幅・配置。既存のレスポンシブ用途を維持 |

連結形状、余白、文字階層、アニメーション方針はPyriteで管理します。slotに独立した操作を無秩序に追加せず、分割行・アクションカードを利用してください。

## Aboutの入力

```kotlin
AboutScreen(
    info = AboutInfo("My App", "Beta v1.2.3 (123)"),
    overview = AboutOverviewContent(
        channel = AboutDetail("Channel", "Beta"),
        build = AboutDetail("Build", "123"),
        version = AboutDetail("Version", "v1.2"),
        attribution = AboutAttribution("Forked from", "Upstream", "https://example.org")
    ),
    links = listOf(AboutLink("source", "Source", "https://example.org")),
    onLinkClick = { openUrlInHost(it.url) },
    onAttributionClick = { openUrlInHost(it.url) }
)
```

各コールバックはnullableで、未指定のカードは操作対象になりません。onVersionClickは上段と右下のBuild/Versionカード、onChannelClickは左下、onAttributionClickは上段の帰属リンクです。アプリ識別情報の取得・版の整形・設定保存・遷移・通信はホストで行います。

PyriteThemeの公式テーマ間を移動する処理は互換adapterではなく、テーマ切替時のcompositionと最新callbackを保つために必要です。Nothingで利用するMaterialThemeも公式の基盤として維持します。独立した通常M3スタイルを復活させるものではありません。

## バージョン詳細

`jp.linkserver.pyrite.about.VersionDetailsDialog`にホストが持つ表示値を渡します。`AboutScreen`または`AboutOverviewMosaic`の`onVersionClick = { showVersionDetails = true }`と組み合わせられます。

```kotlin
var showVersionDetails by rememberSaveable { mutableStateOf(false) }

// AboutScreen の onVersionClick で showVersionDetails を true にする
if (showVersionDetails) {
    VersionDetailsDialog(
        versionName = "1.2.3-RC1",
        codename = "Atlas",
        versionCode = 123,
        buildNumber = "Atlas-1.2.3-abc123",
        onDismissRequest = { showVersionDetails = false },
    )
}
```

この例はTrickuildなしで利用できます。Trickuildを使う場合は、生成済みの`PERSONALITY_NUMBER`を`personalityNumber`に渡します。対応は1＝純粋、2＝狂気、3＝冷静、4＝活発、5＝憂鬱です。`null`または範囲外では性格名を省略します。値は選択でき、OK・戻る・ダイアログの外側をタップすると同じコールバックが呼ばれます。

## 配布・検証

この一覧は現在のソースに対応します。Maven/JitPackでは必要APIを含む公開済み固定SHAを指定してください。独立consumerとビルドの確認方法は[検証ガイド](verification-guide.md)を参照してください。

## 画面の共通構造

screenパッケージにPyriteScreenScaffold / PyriteBackButton / PyriteScreenTransition / PyriteNavigationDirectionを追加しました。元のShutUp Scaffoldと旧Glyph Bartyの標準spring遷移を共有するAPIで、Navigationや画面名はホストが管理します。設定/Aboutの内容slotはそのまま利用できます。[元実装との差分・使用例・状態保持](navigation.md)を参照してください。

## 操作を内包するカード

SettingsContentCard、SettingsSlider、SettingsSliderItem、SettingsButtonItemを追加しました。SettingsGroupが連結形状と2dp間隔を管理します。カード面にクリックを設けず、子の公式Button/Sliderが個別に操作を受けます。[API・移植方針](details-cards-and-motion.md)を参照してください。
