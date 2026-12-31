# XeonBsDiff 2.0.0 Consumer ProGuard / R8 Rules
# 保护 JNI 静态绑定方法及 Native 层回调方法，防止代码压缩或混淆导致 UnsatisfiedLinkError / NoSuchMethodError

-keep class com.yzq.bsdiff.core.JniBridge {
    native <methods>;
}

-keep class com.yzq.bsdiff.core.JniNativeCallback {
    public void onProgress(int, long, long);
    public boolean isCancelled();
}
