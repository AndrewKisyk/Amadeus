/*
 * Copyright(c) Live2D Inc. All rights reserved.
 *
 * Use of this source code is governed by the Live2D Open Software license
 * that can be found at http://live2d.com/eula/live2d-open-software-license-agreement_en.html.
 */

package com.live2d.demo.minimum;

import android.app.Activity;

import com.example.yink.amadeus.KurisuCutscene;
import com.example.yink.amadeus.KurisuExpression;
import com.example.yink.amadeus.R;
import com.live2d.demo.LAppDefine;
import com.live2d.sdk.cubism.framework.CubismFramework;
import com.live2d.sdk.cubism.framework.CubismModelSettingJson;
import com.live2d.sdk.cubism.framework.ICubismModelSetting;
import com.live2d.sdk.cubism.framework.effect.CubismLook;
import com.live2d.sdk.cubism.framework.id.CubismId;
import com.live2d.sdk.cubism.framework.id.CubismIdManager;
import com.live2d.sdk.cubism.framework.math.CubismMatrix44;
import com.live2d.sdk.cubism.framework.model.CubismMoc;
import com.live2d.sdk.cubism.framework.model.CubismUserModel;
import com.live2d.sdk.cubism.framework.motion.ACubismMotion;
import com.live2d.sdk.cubism.framework.motion.CubismExpressionMotion;
import com.live2d.sdk.cubism.framework.motion.CubismExpressionUpdater;
import com.live2d.sdk.cubism.framework.motion.CubismMotion;
import com.live2d.sdk.cubism.framework.motion.CubismPhysicsUpdater;
import com.live2d.sdk.cubism.framework.motion.CubismPoseUpdater;
import com.live2d.sdk.cubism.framework.motion.IBeganMotionCallback;
import com.live2d.sdk.cubism.framework.motion.IFinishedMotionCallback;
import com.live2d.sdk.cubism.framework.rendering.CubismRenderer;
import com.live2d.sdk.cubism.framework.rendering.android.CubismRenderTargetAndroid;
import com.live2d.sdk.cubism.framework.rendering.android.CubismRendererAndroid;
import com.live2d.sdk.cubism.framework.utils.CubismDebug;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LAppMinimumModel extends CubismUserModel {
    public LAppMinimumModel(String modelDirName) {
        CubismIdManager idManager = CubismFramework.getIdManager();

        idParamAngleX = idManager.getId("PARAM_ANGLE_X");
        idParamAngleY = idManager.getId("PARAM_ANGLE_Y");
        idParamAngleZ = idManager.getId("PARAM_ANGLE_Z");
        idParamBodyAngleX = idManager.getId("PARAM_BODY_ANGLE_X");
        idParamEyeBallX = idManager.getId("PARAM_EYE_BALL_X");
        idParamEyeBallY = idManager.getId("PARAM_EYE_BALL_Y");

        modelHomeDirectory = modelDirName;
    }

    public void loadAssets(final String dir, final String fileName) {
        modelHomeDirectory = dir;
        String filePath = modelHomeDirectory + fileName;

        // Setup model
        setupModel(filePath);

        // Setup renderer.
        CubismRenderer renderer = CubismRendererAndroid.create(
            LAppMinimumDelegate.getInstance().getWindowWidth(),
            LAppMinimumDelegate.getInstance().getWindowHeight()
        );
        setupRenderer(renderer);

        setupTextures();
    }

    /**
     * Delete the model which LAppModel has.
     */
    public void deleteModel() {
        delete();
    }

    /**
     * レンダラとテクスチャを再構築する。GLコンテキストが破棄された場合に呼び出す。
     */
    public void reloadRenderer() {
        deleteRenderer();

        CubismRenderer renderer = CubismRendererAndroid.create(
            LAppMinimumDelegate.getInstance().getWindowWidth(),
            LAppMinimumDelegate.getInstance().getWindowHeight()
        );
        setupRenderer(renderer);

        setupTextures();
    }

    /**
     * モデルの更新処理。モデルのパラメーターから描画状態を決定する
     */
    public void update() {
        isUpdated(false);

        final float deltaTimeSeconds = LAppMinimumPal.getDeltaTime();
        _userTimeSeconds += deltaTimeSeconds;

        // モーションによるパラメーター更新の有無
        motionUpdated = false;

        // 前回セーブされた状態をロード
        model.loadParameters();

        if (modelSetting.getMotionGroupCount() > 0) {
            if (motionManager.isFinished()) {
                startMotion(LAppDefine.MotionGroup.IDLE.getId(), 0, LAppDefine.Priority.IDLE.getPriority());
            } else {
                motionUpdated = motionManager.updateMotion(model, deltaTimeSeconds);
            }
        }

        // モデルの状態を保存
        model.saveParameters();

        // Mood sets the resting face. Look is added on top, then physics
        // reads the turned head so the hair follows the finger.
        applyFace(_userTimeSeconds);
        if (look != null) {
            dragManager.update(deltaTimeSeconds);
            look.updateParameters(model, dragManager.getX(), dragManager.getY());
        }
        updateScheduler.onLateUpdate(model, deltaTimeSeconds);
        if (KurisuCutscene.active) {
            applyCutscene(false);
        }

        model.update();

        isUpdated(true);
    }

    /**
     * 引数で指定したモーションの再生を開始する。
     *
     * @param group    モーショングループ名
     * @param number   グループ内の番号
     * @param priority 優先度
     * @return 開始したモーションの識別番号を返す。個別のモーションが終了したか否かを判別するisFinished()の引数で使用する。開始できない時は「-1」
     */
    public int startMotion(final String group, int number, int priority) {
        if (priority == LAppDefine.Priority.FORCE.getPriority()) {
            motionManager.setReservationPriority(priority);
        } else if (!motionManager.reserveMotion(priority)) {
            if (LAppDefine.DEBUG_LOG_ENABLE) {
                CubismFramework.coreLogFunction("[APP] cannot start motion.");
            }
            return -1;
        }

        final String fileName = modelSetting.getMotionFileName(group, number);

        // ex) idle_0
        String name = group + "_" + number;

        CubismMotion motion = (CubismMotion) motions.get(name);

        if (motion == null) {
            if (fileName.equals("")) {
                String path = modelHomeDirectory + fileName;

                byte[] buffer;
                buffer = LAppMinimumPal.loadFileAsBytes(path);

                CubismMotion tmpMotion = loadMotion(buffer);
                if (tmpMotion != null) {
                    motion = (CubismMotion) tmpMotion;

                    float fadeInTime = modelSetting.getMotionFadeInTimeValue(group, number);
                    if (fadeInTime != -1.0f) {
                        motion.setFadeInTime(fadeInTime);
                    }

                    float fadeOutTime = modelSetting.getMotionFadeOutTimeValue(group, number);
                    if (fadeOutTime != -1.0f) {
                        motion.setFadeOutTime(fadeOutTime);
                    }
                }
            }
        }

        if (LAppDefine.DEBUG_LOG_ENABLE) {
            CubismFramework.coreLogFunction("[APP] start motion: " + group + "_" + number);
        }

        return motionManager.startMotionPriority(motion, priority);
    }

    public void draw(CubismMatrix44 matrix) {
        if (model == null) {
            Activity host = LAppMinimumDelegate.getInstance().getActivity();
            if (host != null && !host.isFinishing()) {
                host.finish();
            }
            return;
        }

        // キャッシュ変数の定義を避けるために、multiplyByMatrix()ではなく、multiply()を使用する。
        CubismMatrix44.multiply(
            modelMatrix.getArray(),
            matrix.getArray(),
            matrix.getArray()
        );

        this.<CubismRendererAndroid>getRenderer().setMvpMatrix(matrix);
        this.<CubismRendererAndroid>getRenderer().drawModel();
    }

    public CubismRenderTargetAndroid getRenderingBuffer() {
        return renderingBuffer;
    }

    /**
     * .moc3ファイルの整合性をチェックする。
     *
     * @param mocFileName MOC3ファイル名
     * @return MOC3に整合性があるかどうか。整合性があればtrue。
     */
    public boolean hasMocConsistencyFromFile(String mocFileName) {
        assert mocFileName != null && !mocFileName.isEmpty();

        String path = mocFileName;
        path = modelHomeDirectory + path;

        byte[] buffer = LAppMinimumPal.loadFileAsBytes(path);
        boolean consistency = CubismMoc.hasMocConsistency(buffer);

        if (!consistency) {
            CubismDebug.cubismLogInfo("Inconsistent MOC3.");
        } else {
            CubismDebug.cubismLogInfo("Consistent MOC3.");
        }

        return consistency;
    }

    private void applyFace(float timeSeconds) {
        if (KurisuCutscene.active) {
            applyCutscene(true);
            return;
        }
        int mood = KurisuExpression.mood;
        float eyeL = 1f;
        float eyeR = 1f;
        float eyeSmile = 0f;
        float browY = 0f;
        float browAngle = 0f;
        float browForm = 0f;
        float mouthForm = 0f;
        float cheek = 0f;
        float angleX = 0f;
        float angleZ = 0f;

        if (mood == R.drawable.kurisu_happy) {
            eyeSmile = 1f;
            mouthForm = 0.8f;
            cheek = 0.35f;
            browY = 0.35f;
        } else if (mood == R.drawable.kurisu_pissed) {
            eyeL = 0.85f;
            eyeR = 0.85f;
            browY = -0.7f;
            browAngle = -0.6f;
            mouthForm = -0.55f;
        } else if (mood == R.drawable.kurisu_annoyed) {
            browY = -0.45f;
            browAngle = -0.35f;
            mouthForm = -0.25f;
        } else if (mood == R.drawable.kurisu_angry) {
            browY = -1f;
            browAngle = -1f;
            browForm = -0.6f;
            mouthForm = -1f;
        } else if (mood == R.drawable.kurisu_blush) {
            eyeSmile = 0.45f;
            cheek = 1f;
            mouthForm = 0.25f;
            browY = 0.2f;
        } else if (mood == R.drawable.kurisu_side) {
            angleX = 18f;
            angleZ = 6f;
        } else if (mood == R.drawable.kurisu_sad) {
            eyeL = 0.65f;
            eyeR = 0.65f;
            browY = -0.35f;
            browForm = 0.8f;
            mouthForm = -0.7f;
        } else if (mood == R.drawable.kurisu_eyes_closed) {
            eyeL = 0.05f;
            eyeR = 0.05f;
            mouthForm = 0.1f;
        } else if (mood == R.drawable.kurisu_winking) {
            eyeL = 0f;
            eyeR = 1f;
            eyeSmile = 0.7f;
            mouthForm = 0.65f;
            cheek = 0.2f;
        } else if (mood == R.drawable.kurisu_disappointed) {
            eyeL = 0.55f;
            eyeR = 0.55f;
            browY = -0.25f;
            mouthForm = -0.4f;
        } else if (mood == R.drawable.kurisu_indifferent) {
            eyeL = 0.75f;
            eyeR = 0.75f;
            browY = -0.15f;
        } else if (mood == R.drawable.kurisu_sided_pleasant) {
            angleX = 14f;
            eyeSmile = 0.55f;
            mouthForm = 0.6f;
            cheek = 0.25f;
        } else if (mood == R.drawable.kurisu_sided_worried) {
            angleX = 14f;
            browY = 0.45f;
            browForm = 0.4f;
            mouthForm = -0.2f;
        }

        boolean eyesLocked = mood == R.drawable.kurisu_eyes_closed || mood == R.drawable.kurisu_winking;
        if (!eyesLocked && (timeSeconds % 3.8f) < 0.12f) {
            eyeL = 0f;
            eyeR = 0f;
        }

        float breath = (float) (Math.sin(timeSeconds * 1.4) * 0.5 + 0.5);
        float mouthOpen = speechMouth();

        setFace("PARAM_EYE_L_OPEN", eyeL);
        setFace("PARAM_EYE_R_OPEN", eyeR);
        setFace("PARAM_EYE_L_SMILE", eyeSmile);
        setFace("PARAM_EYE_R_SMILE", eyeSmile);
        setFace("PARAM_BROW_L_Y", browY);
        setFace("PARAM_BROW_R_Y", browY);
        setFace("PARAM_BROW_L_ANGLE", browAngle);
        setFace("PARAM_BROW_R_ANGLE", browAngle);
        setFace("PARAM_BROW_L_FORM", browForm);
        setFace("PARAM_BROW_R_FORM", browForm);
        setFace("PARAM_MOUTH_FORM", mouthForm);
        setFace("PARAM_MOUTH_OPEN_Y", mouthOpen);
        setFace("PARAM_CHEEK", cheek);
        setFace("PARAM_ANGLE_X", angleX);
        setFace("PARAM_ANGLE_Z", angleZ);
        setFace("PARAM_BREATH", breath);
    }

    private void applyCutscene(boolean forPhysics) {
        float t = KurisuCutscene.time;
        boolean talking = (t >= 2.3f && t < 2.6f) || (t >= 3.4f && t < 4.9f) || (t >= 5.4f  && t < 6.5f);
        float voice = talking ? speechMouth() : 0f;
        KurisuCutscene.sample(voice);
        float bodyX = KurisuCutscene.bodyX;
        float bodyZ = KurisuCutscene.bodyZ;
        float angleX = KurisuCutscene.angleX;
        float angleZ = KurisuCutscene.angleZ;
        if (forPhysics) {
            bodyX += (float) (Math.sin(t * 46.0) * 8.0 + Math.sin(t * 29.0) * 5.0);
            bodyZ += (float) (Math.sin(t * 37.0 + 1.1) * 7.0 + Math.sin(t * 24.0 + 0.6) * 4.0);
        }
        setFace("PARAM_EYE_L_OPEN", KurisuCutscene.eyeOpen);
        setFace("PARAM_EYE_R_OPEN", KurisuCutscene.eyeOpen);
        setFace("PARAM_EYE_L_SMILE", KurisuCutscene.eyeSmile);
        setFace("PARAM_EYE_R_SMILE", KurisuCutscene.eyeSmile);
        setFace("PARAM_EYE_BALL_X", 0f);
        setFace("PARAM_EYE_BALL_Y", 0f);
        setFace("PARAM_BROW_L_Y", KurisuCutscene.browLY);
        setFace("PARAM_BROW_R_Y", KurisuCutscene.browRY);
        setFace("PARAM_BROW_L_X", KurisuCutscene.browLX);
        setFace("PARAM_BROW_R_X", KurisuCutscene.browRX);
        setFace("PARAM_BROW_L_ANGLE", KurisuCutscene.browLAngle);
        setFace("PARAM_BROW_R_ANGLE", KurisuCutscene.browRAngle);
        setFace("PARAM_BROW_L_FORM", KurisuCutscene.browLForm);
        setFace("PARAM_BROW_R_FORM", KurisuCutscene.browRForm);
        float mouthForm = KurisuCutscene.mouthForm;
        float mouthOpen = 0f;
        if (t >= 2.3f) {
            mouthForm = 1f;
            if (talking) {
                float flap = (float) (Math.sin(t * 36.0) + 0.65 * Math.sin(t * 61.0 + 0.7));
                mouthOpen = flap > 0f ? 1f : 0f;
            }
        }
        setFace("PARAM_MOUTH_FORM", mouthForm);
        setFace("PARAM_MOUTH_OPEN_Y", mouthOpen);
        setFace("PARAM_CHEEK", KurisuCutscene.cheek);
        setFace("PARAM_ANGLE_X", angleX);
        setFace("PARAM_ANGLE_Y", KurisuCutscene.angleY);
        setFace("PARAM_ANGLE_Z", angleZ);
        setFace("PARAM_BODY_ANGLE_X", bodyX);
        setFace("PARAM_BODY_ANGLE_Y", KurisuCutscene.bodyY);
        setFace("PARAM_BODY_ANGLE_Z", bodyZ);
        setFace("PARAM_BREATH", KurisuCutscene.breath);
    }

    private float speechMouth() {
        if (!KurisuExpression.speaking) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, (KurisuExpression.mouthOpen - 20f) / 80f));
    }

    private void setFace(String parameterId, float value) {
        model.setParameterValue(CubismFramework.getIdManager().getId(parameterId), value);
    }

    // model3.jsonからモデルを生成する
    private boolean setupModel(String model3JsonPath) {
        byte[] model3Json = LAppMinimumPal.loadFileAsBytes(model3JsonPath);

        CubismModelSettingJson modelSetting = null;
        modelSetting = new CubismModelSettingJson(model3Json);

        if (modelSetting != null) {
            this.modelSetting = modelSetting;
        }

        // model3.jsonが上手く読み込まれていない場合終了する
        if (this.modelSetting.getJson() == null) {
            if (LAppDefine.DEBUG_LOG_ENABLE) {
                CubismFramework.coreLogFunction("[ERROR]model3.json is not found");
            }
            LAppMinimumDelegate.getInstance().getActivity().finish();
        }

        // Load Cubism Model
        {
            String path = this.modelSetting.getModelFileName();
            if (!path.equals("")) {
                String modelPath = modelHomeDirectory + path;
                byte[] buffer = LAppMinimumPal.loadFileAsBytes(modelPath);

                loadModel(buffer, mocConsistency);
            }
        }

        // load expression files(.exp3.json)
        // 表情モーションの読み込み
        if (this.modelSetting.getExpressionCount() > 0) {
            final int count = this.modelSetting.getExpressionCount();

            for (int i = 0; i < count; i++) {
                String name = this.modelSetting.getExpressionName(i);

                String path = this.modelSetting.getExpressionFileName(i);
                String modelPath = modelHomeDirectory + path;

                byte[] buffer = LAppMinimumPal.loadFileAsBytes(modelPath);

                CubismExpressionMotion motion = loadExpression(buffer);

                expressions.put(name, motion);
            }

            updateScheduler.addUpdatableList(new CubismExpressionUpdater(expressionManager));
        }

        // Pose
        {
            String path = this.modelSetting.getPoseFileName();
            if (!path.equals("")) {
                String modelPath = modelHomeDirectory + path;

                byte[] buffer = LAppMinimumPal.loadFileAsBytes(modelPath);

                loadPose(buffer);
            }
            if (pose != null) {
                updateScheduler.addUpdatableList(new CubismPoseUpdater(pose));
            }
        }

        // Physics
        {
            String path = this.modelSetting.getPhysicsFileName();
            if (!path.equals("")) {
                String modelPath = modelHomeDirectory + path;
                byte[] buffer = LAppMinimumPal.loadFileAsBytes(modelPath);

                loadPhysics(buffer);
            }
            if (physics != null) {
                updateScheduler.addUpdatableList(new CubismPhysicsUpdater(physics));
            }
        }

        // Load UserData
        {
            String path = this.modelSetting.getUserDataFile();
            if (!path.equals("")) {
                String modelPath = modelHomeDirectory + path;
                byte[] buffer = LAppMinimumPal.loadFileAsBytes(modelPath);

                loadUserData(buffer);
            }
        }

        // Look
        {
            look = CubismLook.create();

            List<CubismLook.LookParameterData> lookParameters = new ArrayList<CubismLook.LookParameterData>();
            lookParameters.add(new CubismLook.LookParameterData(idParamAngleX, 30.0f));
            lookParameters.add(new CubismLook.LookParameterData(idParamAngleY, 0.0f, 30.0f));
            lookParameters.add(new CubismLook.LookParameterData(idParamAngleZ, 0.0f, 0.0f, -30.0f));
            lookParameters.add(new CubismLook.LookParameterData(idParamBodyAngleX, 10.0f));
            lookParameters.add(new CubismLook.LookParameterData(idParamEyeBallX, 1.0f));
            lookParameters.add(new CubismLook.LookParameterData(idParamEyeBallY, 0.0f, 1.0f));

            look.setParameters(lookParameters);
        }

        updateScheduler.sortUpdatableList();


        // Set layout
        Map<String, Float> layout = new HashMap<String, Float>();
        this.modelSetting.getLayoutMap(layout);

        // If layout information exists, the model matrix is set up from it.
        if (this.modelSetting.getLayoutMap(layout)) {
            modelMatrix.setupFromLayout(layout);
        }

        model.saveParameters();

        // Load motions
        for (int i = 0; i < modelSetting.getMotionGroupCount(); i++) {
            String group = modelSetting.getMotionGroupName(i);
            preLoadMotionGroup(group);
        }

        motionManager.stopAllMotions();

        return true;
    }

    /**
     * モーションデータをグループ名から一括でロードする。
     * モーションデータの名前はModelSettingから取得する。
     *
     * @param group モーションデータのグループ名
     **/
    private void preLoadMotionGroup(final String group) {
        final int count = modelSetting.getMotionCount(group);

        for (int i = 0; i < count; i++) {
            // ex) idle_0
            String name = group + "_" + i;

            String path = modelSetting.getMotionFileName(group, i);
            if (!path.equals("")) {
                String modelPath = modelHomeDirectory + path;

                if (LAppDefine.DEBUG_LOG_ENABLE) {
                    CubismFramework.coreLogFunction("[APP]load motion: " + path + " ==>[" + group + "_" + i + "]");
                }

                byte[] buffer;
                buffer = LAppMinimumPal.loadFileAsBytes(modelPath);

                CubismMotion tmp = loadMotion(buffer);
                if (tmp == null) {
                    continue;
                }
                CubismMotion motion = tmp;

                final float fadeInTime = modelSetting.getMotionFadeInTimeValue(group, i);
                if (fadeInTime != -1.0f) {
                    motion.setFadeInTime(fadeInTime);
                }

                final float fadeOutTime = modelSetting.getMotionFadeOutTimeValue(group, i);
                if (fadeOutTime != -1.0f) {
                    motion.setFadeOutTime(fadeOutTime);
                }

                motion.setEffectIds(eyeBlinkIds, lipSyncIds);

                motions.put(name, motion);
            }
        }
    }

    /**
     * OpenGLのテクスチャユニットにテクスチャをロードする
     */
    private void setupTextures() {
        for (int modelTextureNumber = 0; modelTextureNumber < modelSetting.getTextureCount(); modelTextureNumber++) {
            // テクスチャ名が空文字だった場合はロード・バインド処理をスキップ
            if (modelSetting.getTextureFileName(modelTextureNumber).equals("")) {
                continue;
            }

            // OpenGL ESのテクスチャユニットにテクスチャをロードする
            String texturePath = modelSetting.getTextureFileName(modelTextureNumber);
            texturePath = modelHomeDirectory + texturePath;

            LAppMinimumTextureManager.TextureInfo texture =
                LAppMinimumDelegate.getInstance()
                    .getTextureManager()
                    .createTextureFromPngFile(texturePath);
            final int glTextureNumber = texture.id;

            ((CubismRendererAndroid) getRenderer()).bindTexture(modelTextureNumber, glTextureNumber);

            if (LAppDefine.PREMULTIPLIED_ALPHA_ENABLE) {
                this.<CubismRendererAndroid>getRenderer().isPremultipliedAlpha(true);
            } else {
                this.<CubismRendererAndroid>getRenderer().isPremultipliedAlpha(false);
            }
        }
    }

    private ICubismModelSetting modelSetting;
    /**
     * モデルのホームディレクトリ
     */
    private String modelHomeDirectory;
    /**
     * デルタ時間の積算値[秒]
     */
    private float _userTimeSeconds;

    private final List<CubismId> eyeBlinkIds = new ArrayList<CubismId>();
    private final List<CubismId> lipSyncIds = new ArrayList<CubismId>();
    /**
     * 読み込まれているモーションのマップ
     */
    private final Map<String, ACubismMotion> motions = new HashMap<String, ACubismMotion>();
    /**
     * 読み込まれている表情のマップ
     */
    private final Map<String, ACubismMotion> expressions = new HashMap<String, ACubismMotion>();

    /**
     * パラメーターID: ParamAngleX
     */
    private final CubismId idParamAngleX;
    /**
     * パラメーターID: ParamAngleY
     */
    private final CubismId idParamAngleY;
    /**
     * パラメーターID: ParamAngleZ
     */
    private final CubismId idParamAngleZ;
    /**
     * パラメーターID: ParamBodyAngleX
     */
    private final CubismId idParamBodyAngleX;
    /**
     * パラメーターID: ParamEyeBallX
     */
    private final CubismId idParamEyeBallX;
    /**
     * パラメーターID: ParamEyeBallY
     */
    private final CubismId idParamEyeBallY;
    /**
     * 現フレームでメインモーションがパラメーターを更新したか
     */
    private boolean motionUpdated;

    /**
     * フレームバッファ以外の描画先
     */
    private CubismRenderTargetAndroid renderingBuffer = new CubismRenderTargetAndroid();
}
