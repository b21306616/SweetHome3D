/* Both JNI methods have signature (JNIEnv *, jobject) -> void. Forward to the
 * original DLL so its cached field IDs and allocator stay in the same module.
 * The bootstrap loads libyafarayjni.dll from the application cache first. */
#pragma comment(linker, "/export:Java_com_eteks_sweethome3d_j3d_YafarayRenderer_releaseNative=libyafarayjni.Java_com_eteks_sweethome3d_j3d_YafarayRenderer_finalize")
