/*
 * Copyright(c) Live2D Inc. All rights reserved.
 *
 * Use of this source code is governed by the Live2D Open Software license
 * that can be found at http://live2d.com/eula/live2d-open-software-license-agreement_en.html.
 */

package com.live2d.demo.minimum;

import android.util.Log;

import com.example.yink.amadeus.KurisuParallax;
import com.live2d.sdk.cubism.framework.math.CubismMatrix44;
import com.live2d.sdk.cubism.framework.model.CubismModel;
import com.live2d.sdk.cubism.framework.rendering.android.CubismOffscreenManagerAndroid;

/**
 * サンプルアプリケーションにおいてCubismModelを管理するクラス。
 * モデル生成と破棄、タップイベントの処理、モデル切り替えを行う。
 */
public class LAppMinimumLive2DManager {
    public static LAppMinimumLive2DManager getInstance() {
        if (s_instance == null) {
            s_instance = new LAppMinimumLive2DManager();
        }
        return s_instance;
    }

    public static void releaseInstance() {
        if (s_instance != null) {
            CubismOffscreenManagerAndroid.releaseInstance();
        }
        s_instance = null;
    }

    public void loadModel(String modelDirectoryName) {
        String dir = modelDirectoryName + "/";
        model = new LAppMinimumModel(dir);
        model.loadAssets(dir, modelDirectoryName + ".model3.json");
    }

    // モデル更新処理及び描画処理を行う
    public void onUpdate() {
        int width = LAppMinimumDelegate.getInstance().getWindowWidth();
        int height = LAppMinimumDelegate.getInstance().getWindowHeight();
        float aspectRatio = (float) width / (float) height;
        float displayRatio = (float) height / (float) width;

        // モデルで使用するオフスクリーン管理の開始処理
        CubismOffscreenManagerAndroid.getInstance().beginFrameProcess();

        projection.loadIdentity();

        // 描画前コール
        LAppMinimumDelegate.getInstance().getView().preModelDraw(model);

        model.update();
        if (!meshReady) {
            captureMeshBounds();
        }
        // The drawable bounds, not the canvas, are the avatar. Map that box
        // onto the screen so its center sits in the middle of the frame.
        float meshRatio = meshHeight / meshWidth;
        float coverX = Math.max(1.0f, displayRatio / meshRatio);
        float modelScale = 2.0f / meshWidth;
        model.getModelMatrix().setWidth(modelScale * model.getModel().getCanvasWidth());
        model.getModelMatrix().translate(
            -meshCenterX * modelScale,
            -meshCenterY * modelScale
        );
        projection.scale(coverX, coverX * aspectRatio);
        // Foreground moves farther than the background. +Y in clip space is up,
        // while the sensor's Y matches an Android view (positive goes down).
        projection.translate(KurisuParallax.x * 0.12f, -KurisuParallax.y * 0.03f);

        // 必要があればここで乗算する
        if (viewMatrix != null) {
            viewMatrix.multiplyByMatrix(projection);
        }

        model.draw(projection);     // 参照渡しなのでprojectionは変質する

        // 描画後コール
        LAppMinimumDelegate.getInstance().getView().postModelDraw(model);

        // モデルで使用するオフスクリーン管理の終了処理
        CubismOffscreenManagerAndroid.getInstance().endFrameProcess();
        // もし余っているオフスクリーンのリソースを解放したい場合行う処理
        CubismOffscreenManagerAndroid.getInstance().releaseStaleRenderTextures();
    }

    /**
     * 画面をドラッグした時の処理
     *
     * @param x 画面のx座標
     * @param y 画面のy座標
     */
    public void onDrag(float x, float y) {
        model.setDragging(x, y);
    }

    /**
     * 現在のシーンで保持しているモデルを返す
     *
     * @param number モデルリストのインデックス値
     * @return モデルのインスタンスを返す。インデックス値が範囲外の場合はnullを返す
     */
    public LAppMinimumModel getModel(int number) {
        return model;
    }

    /**
     * モデルのオフスクリーンのサイズを設定する。
     *
     * @param width  ウィンドウの幅
     * @param height ウィンドウの高さ
     */
    /**
     * Bounds of the visible mesh in model space, measured once at the rest pose.
     * Guide, sketch and background parts are left out so empty canvas does not
     * count as the character.
     */
    private void captureMeshBounds() {
        CubismModel live2d = model.getModel();
        int partCount = live2d.getPartCount();
        boolean[] skipPart = new boolean[partCount];
        for (int i = 0; i < partCount; i++) {
            if (isHelperArt(live2d.getPartId(i).getString())) {
                skipPart[i] = true;
            }
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (int i = 0; i < partCount; i++) {
                int parent = live2d.getPartParentPartIndex(i);
                if (parent >= 0 && skipPart[parent] && !skipPart[i]) {
                    skipPart[i] = true;
                    grew = true;
                }
            }
        }

        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        int drawableCount = live2d.getDrawableCount();
        for (int i = 0; i < drawableCount; i++) {
            int parent = live2d.getDrawableParentPartIndex(i);
            if (parent >= 0 && parent < partCount && skipPart[parent]) {
                continue;
            }
            if (live2d.getDrawableOpacity(i) <= 0.001f) {
                continue;
            }
            int vertexCount = live2d.getDrawableVertexCount(i);
            float[] vertices = live2d.getDrawableVertexPositions(i);
            if (vertices == null || vertexCount <= 0) {
                continue;
            }
            int limit = Math.min(vertexCount, vertices.length / 2);
            for (int v = 0; v < limit; v++) {
                float x = vertices[v * 2];
                float y = vertices[v * 2 + 1];
                if (x < minX) minX = x;
                if (y < minY) minY = y;
                if (x > maxX) maxX = x;
                if (y > maxY) maxY = y;
            }
        }

        if (minX == Float.POSITIVE_INFINITY || maxX <= minX || maxY <= minY) {
            meshCenterX = 0.0f;
            meshCenterY = 0.0f;
            meshWidth = live2d.getCanvasWidth();
            meshHeight = live2d.getCanvasHeight();
        } else {
            meshCenterX = (minX + maxX) * 0.5f;
            meshCenterY = (minY + maxY) * 0.5f;
            meshWidth = maxX - minX;
            meshHeight = maxY - minY;
        }
        meshReady = true;
        Log.i("Kurisu", "mesh center " + meshCenterX + ", " + meshCenterY
            + " size " + meshWidth + " x " + meshHeight);
    }

    private static boolean isHelperArt(String id) {
        return id.contains("SKETCH")
            || id.contains("BACKGROUND")
            || id.contains("GUIDE")
            || id.equals("ROUGH")
            || id.equals("PSD");
    }

    public void setRenderTargetSize(int width, int height) {
        if (model != null) {
            model.setRenderTargetSize(width, height);
        }
    }

    /**
     * シングルトンインスタンス
     */
    private static LAppMinimumLive2DManager s_instance;

    private LAppMinimumLive2DManager() {
        loadModel("kurisu");
    }

    private LAppMinimumModel model;
    private boolean meshReady;
    private float meshCenterX;
    private float meshCenterY;
    private float meshWidth = 1.0f;
    private float meshHeight = 1.0f;

    private final CubismMatrix44 viewMatrix = CubismMatrix44.create();
    private final CubismMatrix44 projection = CubismMatrix44.create();
}

