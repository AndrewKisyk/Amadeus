/*
 * Copyright(c) Live2D Inc. All rights reserved.
 *
 * Use of this source code is governed by the Live2D Open Software license
 * that can be found at http://live2d.com/eula/live2d-open-software-license-agreement_en.html.
 */

package com.live2d.demo.minimum;

import android.opengl.GLES20;

import com.example.yink.amadeus.KurisuBoot;
import com.example.yink.amadeus.KurisuField;
import com.example.yink.amadeus.KurisuParallax;
import com.example.yink.amadeus.KurisuScreen;
import com.live2d.demo.LAppDefine;
import com.live2d.demo.TouchManager;
import com.live2d.sdk.cubism.framework.math.CubismMatrix44;
import com.live2d.sdk.cubism.framework.math.CubismViewMatrix;
import com.live2d.sdk.cubism.framework.rendering.android.CubismRenderTargetAndroid;

public class LAppMinimumView implements AutoCloseable {
    /**
     * LAppMinimumModelのレンダリング先
     */
    public enum RenderingTarget {
        NONE,   // デフォルトのフレームバッファにレンダリング
        MODEL_FRAME_BUFFER,     // LAppMinimumModelが各自持つフレームバッファにレンダリング
        VIEW_FRAME_BUFFER  // LAppMinimumViewが持つフレームバッファにレンダリング
    }

    public LAppMinimumView() {
        clearColor[0] = 1.0f;
        clearColor[1] = 1.0f;
        clearColor[2] = 1.0f;
        clearColor[3] = 0.0f;
    }

    @Override
    public void close() {
        renderingBuffer.destroyRenderTarget();

        renderingSprite = null;

        if (field != null) {
            field.close();
            field = null;
        }
        if (screen != null) {
            screen.close();
            screen = null;
        }
        if (boot != null) {
            boot.close();
            boot = null;
        }
        if (spriteShader != null) {
            spriteShader.close();
            spriteShader = null;
        }
    }

    // ビューを初期化する
    public void initialize() {
        int width = LAppMinimumDelegate.getInstance().getWindowWidth();
        int height = LAppMinimumDelegate.getInstance().getWindowHeight();

        float ratio = (float) width / (float) height;
        float left = -ratio;
        float right = ratio;
        float bottom = LAppDefine.LogicalView.LEFT.getValue();
        float top = LAppDefine.LogicalView.RIGHT.getValue();

        // デバイスに対応する画面範囲。Xの左端、Xの右端、Yの下端、Yの上端
        viewMatrix.setScreenRect(left, right, bottom, top);
        viewMatrix.scale(LAppDefine.Scale.DEFAULT.getValue(), LAppDefine.Scale.DEFAULT.getValue());

        // 単位行列に初期化
        deviceToScreen.loadIdentity();

        if (width > height) {
            float screenW = Math.abs(right - left);
            deviceToScreen.scaleRelative(screenW / width, -screenW / width);
        } else {
            float screenH = Math.abs(top - bottom);
            deviceToScreen.scaleRelative(screenH / height, -screenH / height);
        }
        deviceToScreen.translateRelative(-width * 0.5f, -height * 0.5f);

        // 表示範囲の設定
        viewMatrix.setMaxScale(LAppDefine.Scale.MAX.getValue());   // 限界拡大率
        viewMatrix.setMinScale(LAppDefine.Scale.MIN.getValue());   // 限界縮小率

        // 表示できる最大範囲
        viewMatrix.setMaxScreenRect(
            LAppDefine.LogicalView.LEFT.getValue(),
            LAppDefine.LogicalView.RIGHT.getValue(),
            LAppDefine.LogicalView.BOTTOM.getValue(),
            LAppDefine.MaxLogicalView.TOP.getValue()
        );

        spriteShader = new LAppMinimumSpriteShader();
    }

    // 画像を初期化する
    public void initializeSprite() {
        int windowWidth = LAppMinimumDelegate.getInstance().getWindowWidth();
        int windowHeight = LAppMinimumDelegate.getInstance().getWindowHeight();

        // 画面全体を覆うサイズ
        float x = windowWidth * 0.5f;
        float y = windowHeight * 0.5f;

        if (renderingSprite == null) {
            renderingSprite = new LAppMinimumSprite(x, y, windowWidth, windowHeight, 0, spriteShader.getShaderId());
        } else {
            renderingSprite.resize(x, y, windowWidth, windowHeight);
        }

        LAppMinimumTextureManager.TextureInfo background =
            LAppMinimumDelegate.getInstance().getTextureManager().createTextureFromPngFile("bg1.png");
        backgroundTextureId = background.id;
        if (backgroundSprite == null) {
            backgroundSprite = new LAppMinimumSprite(x, y, windowWidth, windowHeight, backgroundTextureId, spriteShader.getShaderId());
        } else {
            backgroundSprite.resize(x, y, windowWidth, windowHeight);
        }
        if (field == null) {
            field = new KurisuField();
        }
        if (screen == null) {
            screen = new KurisuScreen();
        }
        if (boot == null) {
            boot = new KurisuBoot();
        }
    }

    // 描画する
    public void render() {
        // 画面サイズを取得する。
        int maxWidth = LAppMinimumDelegate.getInstance().getWindowWidth();
        int maxHeight = LAppMinimumDelegate.getInstance().getWindowHeight();

        if (boot != null) {
            boot.advance();
        }
        boolean hideCall = boot != null && boot.hidesCall();
        boolean captured = screen != null && screen.begin(maxWidth, maxHeight);
        if (hideCall) {
            if (boot != null) {
                boot.draw();
            }
            if (captured) {
                screen.end();
            }
            return;
        }

        if (spriteShader != null) {
            GLES20.glUseProgram(spriteShader.getShaderId());
        }

        if (backgroundSprite != null) {
            final float[] backgroundUv = {
                1.0f, 1.0f,
                0.0f, 1.0f,
                0.0f, 0.0f,
                1.0f, 0.0f
            };
            // Drawn larger than the screen so the tilt can slide it
            // without opening a gap at the edge. It lags behind the model.
            float bgScale = 1.12f;
            float bgX = maxWidth * 0.5f - KurisuParallax.x * maxWidth * 0.035f;
            float bgY = maxHeight * 0.5f - KurisuParallax.y * maxHeight * 0.008f;
            backgroundSprite.setWindowSize(maxWidth, maxHeight);
            backgroundSprite.resize(bgX, bgY, maxWidth * bgScale, maxHeight * bgScale);
            backgroundSprite.renderImmediate(backgroundTextureId, backgroundUv);
        }

        if (field != null) {
            field.render(maxWidth, maxHeight);
            if (spriteShader != null) {
                GLES20.glUseProgram(spriteShader.getShaderId());
            }
        }

        // モデルの描画
        LAppMinimumLive2DManager.getInstance().onUpdate();

        // 各モデルが持つ描画ターゲットをテクスチャとする場合
        if (renderingTarget == RenderingTarget.MODEL_FRAME_BUFFER && renderingSprite != null) {
            final float[] uvVertex = {
                1.0f, 1.0f,
                0.0f, 1.0f,
                0.0f, 0.0f,
                1.0f, 0.0f
            };

            LAppMinimumModel model = LAppMinimumLive2DManager.getInstance().getModel(0);
            float alpha = getSpriteAlpha(2);    // 片方のみ不透明度を取得できるようにする。

            renderingSprite.setColor(1.0f, 1.0f, 1.0f, alpha);

            if (model != null) {
                renderingSprite.setWindowSize(maxWidth, maxHeight);
                renderingSprite.renderImmediate(model.getRenderingBuffer().getColorBuffer()[0], uvVertex);
            }
        }

        if (boot != null) {
            boot.draw();
        }
        if (captured) {
            screen.end();
        }
    }

    /**
     * モデル1体を描画する直前にコールされる
     *
     * @param refModel モデルデータ
     */
    public void preModelDraw(LAppMinimumModel refModel) {
        // 別のレンダリングターゲットへ向けて描画する場合の使用するレンダーターゲット
        CubismRenderTargetAndroid useTarget;

        // 別のレンダリングターゲットへ向けて描画する場合
        if (renderingTarget != RenderingTarget.NONE) {

            // 使用するターゲット
            useTarget = (renderingTarget == RenderingTarget.VIEW_FRAME_BUFFER)
                ? renderingBuffer
                : refModel.getRenderingBuffer();

            // 描画ターゲット内部未作成の場合はここで作成
            if (!useTarget.isValid()) {
                int width = LAppMinimumDelegate.getInstance().getWindowWidth();
                int height = LAppMinimumDelegate.getInstance().getWindowHeight();

                // モデル描画キャンバス
                useTarget.createRenderTarget(width, height, null);
            }
            // レンダリング開始
            useTarget.beginDraw();
            useTarget.clear(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);   // 背景クリアカラー
        }
    }

    /**
     * モデル1体を描画した直後にコールされる
     *
     * @param refModel モデルデータ
     */
    public void postModelDraw(LAppMinimumModel refModel) {
        CubismRenderTargetAndroid useTarget = null;

        // 別のレンダリングターゲットへ向けて描画する場合
        if (renderingTarget != RenderingTarget.NONE) {
            // 使用するターゲット
            useTarget = (renderingTarget == RenderingTarget.VIEW_FRAME_BUFFER)
                ? renderingBuffer
                : refModel.getRenderingBuffer();

            // レンダリング終了
            useTarget.endDraw();

            // LAppViewの持つフレームバッファを使うなら、スプライトへの描画はこことなる
            if (renderingTarget == RenderingTarget.VIEW_FRAME_BUFFER && renderingSprite != null) {
                final float[] uvVertex = {
                    1.0f, 1.0f,
                    0.0f, 1.0f,
                    0.0f, 0.0f,
                    1.0f, 0.0f
                };
                renderingSprite.setColor(1.0f, 1.0f, 1.0f, getSpriteAlpha(0));

                // 画面サイズを取得する。
                int maxWidth = LAppMinimumDelegate.getInstance().getWindowWidth();
                int maxHeight = LAppMinimumDelegate.getInstance().getWindowHeight();

                renderingSprite.setWindowSize(maxWidth, maxHeight);
                renderingSprite.renderImmediate(useTarget.getColorBuffer()[0], uvVertex);
            }
        }
    }

    /**
     * レンダリング先を切り替える
     *
     * @param targetType レンダリング先
     */
    public void switchRenderingTarget(RenderingTarget targetType) {
        renderingTarget = targetType;
    }

    /**
     * タッチされたときに呼ばれる
     *
     * @param pointX スクリーンX座標
     * @param pointY スクリーンY座標
     */
    public void onTouchesBegan(float pointX, float pointY) {
        touchManager.touchesBegan(pointX, pointY);
        lookAt(pointX, pointY);
    }

    /**
     * タッチしているときにポインターが動いたら呼ばれる
     *
     * @param pointX スクリーンX座標
     * @param pointY スクリーンY座標
     */
    public void onTouchesMoved(float pointX, float pointY) {
        touchManager.touchesMoved(pointX, pointY);
        lookAt(pointX, pointY);
    }

    /**
     * Map a finger on the screen to the -1..1 drag the viewer uses,
     * so the head and eyes turn toward that point.
     */
    private void lookAt(float pointX, float pointY) {
        int width = LAppMinimumDelegate.getInstance().getWindowWidth();
        int height = LAppMinimumDelegate.getInstance().getWindowHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float dragX = Math.max(-1f, Math.min(1f, (pointX / width) * 2f - 1f));
        float dragY = Math.max(-1f, Math.min(1f, 1f - (pointY / height) * 2f));
        LAppMinimumLive2DManager.getInstance().onDrag(dragX, dragY);
    }

    /**
     * タッチが終了したら呼ばれる
     *
     * @param pointX スクリーンX座標
     * @param pointY スクリーンY座標
     */
    public void onTouchesEnded(float pointX, float pointY) {
        // タッチ終了
        LAppMinimumLive2DManager live2DManager = LAppMinimumLive2DManager.getInstance();
        live2DManager.onDrag(0.0f, 0.0f);

        // シングルタップ
        // 論理座標変換した座標を取得
        float x = deviceToScreen.transformX(touchManager.getLastX());
        // 論理座標変換した座標を取得
        float y = deviceToScreen.transformY(touchManager.getLastY());
    }

    /**
     * X座標をView座標に変換する
     *
     * @param deviceX デバイスX座標
     * @return ViewX座標
     */
    public float transformViewX(float deviceX) {
        // 論理座標変換した座標を取得
        float screenX = deviceToScreen.transformX(deviceX);
        // 拡大、縮小、移動後の値
        return viewMatrix.invertTransformX(screenX);
    }

    /**
     * Y座標をView座標に変換する
     *
     * @param deviceY デバイスY座標
     * @return ViewY座標
     */
    public float transformViewY(float deviceY) {
        // 論理座標変換した座標を取得
        float screenY = deviceToScreen.transformY(deviceY);
        // 拡大、縮小、移動後の値
        return viewMatrix.invertTransformY(screenY);
    }

    /**
     * レンダリング先をデフォルト以外に切り替えた際の背景クリア色設定
     *
     * @param r 赤(0.0~1.0)
     * @param g 緑(0.0~1.0)
     * @param b 青(0.0~1.0)
     */
    public void setRenderingTargetClearColor(float r, float g, float b) {
        clearColor[0] = r;
        clearColor[1] = g;
        clearColor[2] = b;
    }

    /**
     * 別レンダリングターゲットにモデルを描画するサンプルで描画時のαを決定する
     *
     * @param assign α値の算出に使用する値
     * @return 算出されたα値
     */
    public float getSpriteAlpha(int assign) {
        // assignの数値に応じて適当な差をつける
        float alpha = 0.25f + (float) assign * 0.5f;

        // サンプルとしてαに適当な差をつける
        if (alpha > 1.0f) {
            alpha = 1.0f;
        }
        if (alpha < 0.1f) {
            alpha = 0.1f;
        }
        return alpha;
    }

    /**
     * Return rendering target enum instance.
     *
     * @return rendering target
     */
    public RenderingTarget getRenderingTarget() {
        return renderingTarget;
    }

    private final CubismMatrix44 deviceToScreen = CubismMatrix44.create(); // デバイス座標からスクリーン座標に変換するための行列
    private final CubismViewMatrix viewMatrix = new CubismViewMatrix();   // 画面表示の拡縮や移動の変換を行う行列

    /**
     * レンダリング先の選択肢
     */
    private RenderingTarget renderingTarget = RenderingTarget.NONE;
    private LAppMinimumSprite backgroundSprite;
    private int backgroundTextureId;
    private KurisuField field;
    private KurisuScreen screen;
    private KurisuBoot boot;

    /**
     * レンダリングターゲットのクリアカラー
     */
    private final float[] clearColor = new float[4];

    private CubismRenderTargetAndroid renderingBuffer = new CubismRenderTargetAndroid();

    private LAppMinimumSprite renderingSprite;

    private final TouchManager touchManager = new TouchManager();

    /**
     * シェーダー作成委譲クラス
     */
    private LAppMinimumSpriteShader spriteShader;
}
