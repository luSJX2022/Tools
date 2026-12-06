package com.qzkt.timetable.ui.tools

import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

/**
 * 系统生物识别（指纹 / 面容）的薄封装。
 *
 * 用 androidx 的 [BiometricPrompt] 而不是自己调 FingerprintManager：
 * 后者在 Android 9+ 已废弃，且不覆盖面容；BiometricPrompt 是统一入口，
 * 系统自己决定用指纹还是面容，界面上也只显示系统原生的那个弹窗。
 *
 * **不做任何密钥派生** —— 生物识别在这里只是「放行开关」，
 * 不参与加密（本工具本来就用明文存条目，见 KeyGuardStore 的说明）。
 */
internal object BiometricUnlock {

    /** 设备能不能用生物识别（有硬件 + 已录入指纹/面容 + 没被锁）。 */
    fun canUse(context: Context): Boolean {
        val result = BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    /**
     * 弹出系统识别框。
     *
     * @param onSuccess 识别通过
     * @param onFail 识别失败/取消/不可用；reason 是可以直接展示给人看的中文
     */
    fun prompt(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFail: (reason: String) -> Unit,
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // 用户取消（包括点「使用密码」退到系统别的路径）不算错误，但也要给个提示
                onFail(errString.toString())
            }

            override fun onAuthenticationFailed() {
                // 单次识别失败（比如手指没放正）：系统会自动重试，这里不打扰用户
            }
        }
        val biometricPrompt = BiometricPrompt(activity, executor, callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁密钥守护")
            .setSubtitle("验证指纹或面容以查看验证码")
            // 不允许退回设备密码：那样就和「数字密码」这条路径重复了，
            // 而且会让用户以为设了生物识别却能用锁屏密码绕过。
            .setNegativeButtonText("取消")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        biometricPrompt.authenticate(info)
    }
}
