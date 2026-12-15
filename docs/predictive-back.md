# 予測型戻る

## 導入

```kotlin
fun parent() = when (page) {
    Page.Home -> null
    Page.Settings -> Page.Home
    Page.About -> aboutOrigin
}
PyriteScreenTransition(
    targetState = page,
    direction = { a, b ->
        if (b.depth > a.depth) PyriteNavigationDirection.Forward
        else PyriteNavigationDirection.Backward
    },
    backTarget = parent(),
    onBack = { parent()?.let { page = it } }
) { shown -> Screen(shown) }
```

戻り先はホストが副作用なしで計算します。階層の深さは通常遷移の向きにだけ使います。
`contentKey` は保存可能で画面を一意に識別できる値にしてください。同じキーの再利用は保存状態に加えプレビューも共有します。
`onBack` は確定時に指定先へ一度だけ遷移してください。ヘッダーからは従来の処理を直接呼べます。
ルートでは null を渡します。ドロワー、未保存確認、選択解除のように戻り先を確定できない場合も null にし、
その操作用のハンドラーで処理します。子の有効なハンドラーを優先します。ダイアログは自身のウィンドウで処理します。

既存のオーバーロードは戻るイベントを登録しません。新しいオーバーロードでも通常のスライド、フェードと保存キーは同じです。
独自の通常遷移が必要な場合は `transitionSpec` を渡せます。予測型の確定後は通常の入退場を省略します。

## イベントと描画

- API 26–33 では進捗なしの戻る処理を使います。API 34–35 ではシステムが配信する進捗と単調時計を使います。
  API 36 以降は有効なフレーム時刻を優先します。ボタンの EDGE_NONE でも正の進捗が来ればプレビューし、進捗がなければ通常遷移します。
  アプリの Manifest で `android:enableOnBackInvokedCallback="true"` を指定してください。ライブラリは上書きしません。
- Activity Compose 1.13.0 の PredictiveBackHandler は開始時に Flow を作り、進行イベントだけを送ります。
  正常終了は確定、キャンセルは中断で、収集が必須です。開始座標を保持するため OnBackPressedCallback をライフサイクルに登録します。
  ホストの状態反映時に有効性を更新し、画面キー、親キー、サイズの変更や停止時には以前の操作を破棄します。
- API 34 以降では、安定した親画面から子へ進む際に Compose の描画をメモリ内の画像に固定します。
  保存先はホスト内だけで最大4枚です。進入画面を再構成しないため通信、権限要求、フォーカス、入力、読み上げ、BackHandler、
  SaveableStateProvider がプレビューで追加されません。退場画面は生きたままです。キャンセルでは保存状態に触れません。
- 画像は最後に描画した時点の内容です。テーマやデータの変化は遷移後に反映されます。
  初回の直接起動、Activity 再生成後、サイズ変更、連続遷移の途中、未描画・破棄済みの親などで画像がなければ通常遷移します。
  SurfaceView や別 Window の画素は対象外です。直前の画面の画像化に時間とメモリを使います。

## AOSP との対応

[android-17.0.0_r2](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-17.0.0_r2)
（CP4A.261205.010、frameworks/base `008444ab4b0b846a884dcbe6de97d8d5cd4e7451`）を参照しました。

| 参照元 | Pyrite での対応 |
| --- | --- |
| [Shell/back](https://android.googlesource.com/platform/frameworks/base/+/008444ab4b0b846a884dcbe6de97d8d5cd4e7451/libs/WindowManager/Shell/src/com/android/wm/shell/back/) の DefaultCrossActivityBackAnimation.kt、CrossActivityBackAnimation.kt、ProgressVelocityTracker.kt | BackMotion.kt、ScreenBackCallback.kt の矩形、暗幕、速度、確定 |
| 同ディレクトリの BackAnimationBackground.java、BackAnimationConstants.java | タスク背景を Material の surface で代用。ステータスバーの外観変更と解除しきい値 0.20 は適用しない |
| libs/WindowManager/Shell/res/values/dimen.xml、同 Shell/shared/src/com/android/wm/shell/shared/animation/Interpolators.java | 余白・移動量、EMPHASIZED の2区間を PathInterpolator に指定 |
| core/java/android/view/animation/BackGestureInterpolator.java、android/animation/ValueAnimator.java、com/android/internal/dynamicanimation/animation/SpringForce.java（いずれも core/java 配下） | ジェスチャー曲線、時間補間、減衰振動の解析解 |
| core/java/android/window の BackEvent.java、BackProgressAnimator.java、WindowOnBackInvokedDispatcher.java | エッジ、時刻、OS 側の平滑化、キャンセルとボタン入力 |
| core/java/com/android/internal/policy/ScreenDecorationsUtils.java | 公開 WindowInsets の取得可能な角丸半径の最小値。情報がなければ 0 |

ジェスチャー進捗を (0.1,0.1)、(0,1) の三次ベジェで補間します。退場面は中央から 85% へ縮小し、
右端以外では右余白が 8dp になるよう移動します。RTL でも物理端の判定は同じです。
進入面は中央から min(0.95, 1−2r/H) 倍、左へ max(縮小幅×0.15, 96dp) 移動した位置からさらに 85% へ縮小します。
Y は開始位置との差を高さの半分で正規化して 1 で制限し、1−(1−x)² を掛け、上下の空きから 8dp を引いた範囲で両面を同量移動します。
背景、進入面、黒い暗幕（システムの夜間モードで 0.8、通常 0.2）、退場面の順です。

確定は 450ms（端末のアニメーション倍率に従う）。u=(1−cos(πt))/2 とし、矩形だけをさらに EMPHASIZED で補間します。
退場先は全画面矩形を現在の左端＋96dp だけ右へ移した位置、進入先は全画面です。
退場面の alpha は max(1−5u,0)、暗幕は初期値×(1−u) です。
補間済み進捗の VelocityTracker 速度に 100×0.15 を掛け、左右端のみさらに2倍にします。
進捗 0.1 未満なら最低 120、範囲を 0–1000 に制限して負方向の初速にします。
剛性 200、減衰比 0.75 の反動を両矩形の中心に適用し、復帰倍率は 1 が上限です。
キャンセル時は OS からの進捗をそのまま描画し、残差だけを臨界減衰で戻します。

Shell と異なり変形範囲はホスト内です。システムバー、タスクのレターボックス、フリーフォーム、バブル、
非公開の角丸調整値、Shell の Insets 補正は再現しません。バーの模造や Window への追加設定は行いません。
入力の配信時刻、Compose のフレーム開始時刻、スプリングの終了判定、画像の再サンプリングによる差もあり得ます。
検証方法は[検証ガイド](verification-guide.md)を参照してください。
