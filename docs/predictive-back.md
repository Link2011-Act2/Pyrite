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
    isRoot = page == Page.Home,
    onBack = { parent()?.let { page = it } }
) { shown -> Screen(shown) }
```

戻り先はホストが副作用なしで計算します。階層の深さは通常遷移の向きにだけ使います。
`contentKey` は保存可能で画面を一意に識別できる値にしてください。同じキーの再利用は保存状態に加えプレビューも共有します。
`onBack` は確定時に指定先へ一度だけ遷移してください。ヘッダーからは従来の処理を直接呼べます。
ルートでは null を渡します。ドロワー、未保存確認、選択解除のように戻り先を確定できない場合も null にし、
その操作用のハンドラーで処理します。子の有効なハンドラーを優先します。ダイアログは自身のウィンドウで処理します。

親を受け取らないオーバーロードは戻るイベントを登録しません。親を渡しても通常のスライド、フェードと保存キーは同じです。
独自の通常遷移が必要な場合は `transitionSpec` を渡せます。予測型の確定後は通常の入退場を省略します。

## イベントと描画

- API 26–33 では BackHandler と通常遷移だけを使い、録画レイヤーや画像キャッシュを作りません。API 34–35 ではシステムが配信する進捗と単調時計を使います。
  API 36 以降は有効なフレーム時刻を優先します。ボタンの EDGE_NONE でも正の進捗が来ればプレビューし、進捗がなければ通常遷移します。
  アプリの Manifest で `android:enableOnBackInvokedCallback="true"` を指定してください。ライブラリは上書きしません。
- Activity Compose 1.13.0 の PredictiveBackHandler は開始時に Flow を作り、進行イベントだけを送ります。
  正常終了は確定、キャンセルは中断で、収集が必須です。開始座標を保持するため OnBackPressedCallback をライフサイクルに登録します。
  ホストの状態反映時に有効性を更新し、画面キー、親キー、サイズの変更や停止時には以前の操作を破棄します。
- API 34 以降では、安定した親画面から子へ進む際に Compose の描画をメモリ内の画像に固定します。
  画像はホストごとに区別し、プロセス共通の上限を設けます。進入画面を再構成しないため通信、権限要求、フォーカス、入力、読み上げ、BackHandler、
  SaveableStateProvider がプレビューで追加されません。退場画面は生きたままです。キャンセルでは保存状態に触れません。
- 画像は最後に描画した時点の内容です。データの変化は遷移後に反映されます。
  初回の直接起動、Activity 再生成後、サイズ変更、連続遷移の途中、未描画・破棄済みの親などで画像がなければ通常遷移します。
  SurfaceView や別 Window の画素は対象外です。直前の画面の画像化に時間とメモリを使います。

## 画像の寿命とメモリ予算

通常は合計4枚かつ40 MiB、ActivityManager が低 RAM と判定した場合は2枚かつ20 MiBです。
1枚を幅 × 高さ × 4 バイトで見積もります。1080×2400 は約9.89 MiB、1224×2720 は約12.70 MiBで、
前者なら4階層、後者なら直近3階層を優先する設定です。画像の縮小はしません。
これは保持量の目安です。GPU の物理使用量、描画用バッファ、ドライバの一時領域、GC 待ちのメモリとは別です。

すべてのホストでアクセス順を管理します。まず直近の親以外から、次に親の中から使用時刻の古い画像を退去します。
キャプチャ前に1枚分を予約し、予算に収まらない場合は通常遷移に戻します。
ジェスチャー開始時に固定した画像は確定またはキャンセルの描画終了まで同じ予算に含め、退去対象にしません。
メモリ通知で無効になった使用中の画像は表示終了時に手放します。Bitmap の強制 recycle や GC は行いません。

| 契機 | 扱い |
| --- | --- |
| ON_STOP | 操作を中断し、そのホストの直近の親だけを残す |
| TRIM_MEMORY_UI_HIDDEN | プロセス内で最近使用した有効な親を最大1枚残す |
| TRIM_MEMORY_BACKGROUND 以上 | 全ホストの画像と作成予約を破棄する |
| ホスト破棄、サイズ、密度、文字倍率、レイアウト方向、端末構成やテーマの変更 | 対象ホストの画像を無効化する。テーマは surface、onSurface、primary、文字組み、形状を比較する |
| isRoot = true | このホストの過去の画像を消す。保存状態には影響しない |

ルートを明示しない従来の呼び出しでも、表示中の画面自身の古い画像は破棄します。
ドロワーや確認ダイアログで一時的に戻れない間は `isRoot = false` と `backTarget = null` を組み合わせます。
同じ画面での一時停止なら直近の親を保持します。親が同じタブ間の移動では親を撮り直しません。
親自身に戻って別の子に進む場合は、同じキーでも前回の画像を使い回しません。

現在の画面が他の画面の親にならないと分かっているときだけ `recordingEnabled = false` を渡せます。
この画面から戻るときのプレビューは引き続き利用できます。通知や外部イベントで子画面が開く経路も確認してください。
独立した子ホストがある場合は、外側のホストが戻り先になる経路を残し、内側の末端だけ録画を止められます。

Compose 1.12.0 の端末用経路では `toImageBitmap()` が呼び出し元で画像を生成します。
録画レイヤーには子の描画ノードへの参照が含まれるため、親を破棄する前に画像を確定します。
別フレームへの遅延や別スレッドへの移動は行いません。画面変更、停止、破棄、メモリ通知時には
予約を取り消し、古い処理が完了しても結果を再登録しません。

API 34 以降は退場面の変形レイヤーを録画の外側に常設し、Material の背景も固定します。
ジェスチャー開始と取消だけでは録画の経路が変わりません。進捗はレイヤーのプロパティに反映し、
暗幕は濃さが変わったときに更新します。画面自体が更新されればプレビュー中でも変形前の内容を描き直せるため、
取り消してすぐ前進しても、縮小や暗幕が次の親画像に入りません。安定した録画がない場合は通常遷移を使います。
通常時にもレイヤーと背面の描画が残るため、画面全体を頻繁に描き直す場合は実機で負荷を確認してください。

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
