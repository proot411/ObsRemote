// NDI receiver bridge for OBS Remote.
// Receives BGRX/BGRA video frames from an NDI source on the LAN and copies
// them into a direct ByteBuffer owned by the Kotlin side.
//
// Note: Android's ARGB_8888 bitmaps are RGBA *in memory* (R first), while NDI
// delivers B first (BGRX/BGRA) — so R and B are swapped while copying.

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <chrono>
#include <cstring>
#include <string>
#include <thread>

#include "Processing.NDI.Lib.h"

#define TAG "obsremote_ndi"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct ReceiverState {
    NDIlib_recv_instance_t recv = nullptr;
    std::atomic<bool> running{false};
    std::string sourceName;
    std::string sourceUrl;
    bool loggedFrame = false;
    bool loggedFetch = false;
    int fetchCount = 0;
};

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_wolfplayz_obsremote_preview_NdiPreviewEngine_nativeStart(
    JNIEnv *env, jobject /*this*/, jstring jSourceFilter, jstring jExtraIps) {

    if (!NDIlib_initialize()) {
        LOGE("NDIlib_initialize failed");
        return 0;
    }

    const char *filterChars = env->GetStringUTFChars(jSourceFilter, nullptr);
    std::string filter = filterChars ? filterChars : "";
    if (filterChars) env->ReleaseStringUTFChars(jSourceFilter, filterChars);

    // Optional comma-separated IPs to query directly (unicast discovery) —
    // needed when mDNS/broadcast can't cross the network boundary (VPN,
    // container/VM NAT, or an Android emulator).
    std::string extraIps;
    if (jExtraIps) {
        const char *ipChars = env->GetStringUTFChars(jExtraIps, nullptr);
        extraIps = ipChars ? ipChars : "";
        if (ipChars) env->ReleaseStringUTFChars(jExtraIps, ipChars);
    }

    // Discover NDI sources on the LAN (up to ~3 seconds).
    NDIlib_find_create_t findCfg{};
    findCfg.show_local_sources = true;
    findCfg.p_groups = nullptr;
    findCfg.p_extra_ips = extraIps.empty() ? nullptr : extraIps.c_str();
    NDIlib_find_instance_t finder = NDIlib_find_create_v2(&findCfg);
    if (!finder) {
        LOGE("NDIlib_find_create_v2 failed");
        return 0;
    }

    // Deep-copy the chosen source: the finder owns the string pointers, so they
    // dangle as soon as NDIlib_find_destroy runs below.
    NDIlib_source_t source{};
    std::string sourceName, sourceUrl;
    bool found = false;
    for (int attempt = 0; attempt < 30 && !found; ++attempt) {
        uint32_t count = 0;
        const NDIlib_source_t *sources = NDIlib_find_get_current_sources(finder, &count);
        for (uint32_t i = 0; i < count; ++i) {
            const std::string name =
                sources[i].p_ndi_name ? sources[i].p_ndi_name : "";
            if (filter.empty() || name.find(filter) != std::string::npos) {
                sourceName = name;
                sourceUrl = sources[i].p_url_address ? sources[i].p_url_address : "";
                found = true;
                break;
            }
        }
        if (!found) std::this_thread::sleep_for(std::chrono::milliseconds(100));
    }
    NDIlib_find_destroy(finder);

    if (!found) {
        LOGE("No NDI source found (filter: '%s', extra ips: '%s')",
             filter.c_str(), extraIps.c_str());
        return 0;
    }
    // Keep the source strings alive for as long as the receiver exists: NDI
    // connects asynchronously and may read them after nativeStart returns.
    auto *state = new ReceiverState();
    state->sourceName = std::move(sourceName);
    state->sourceUrl = std::move(sourceUrl);
    source.p_ndi_name = state->sourceName.c_str();
    source.p_url_address = state->sourceUrl.empty() ? nullptr : state->sourceUrl.c_str();
    LOGI("Connecting to NDI source: %s (%s)",
         state->sourceName.c_str(), state->sourceUrl.c_str());

    NDIlib_recv_create_v3_t recvCfg{};
    recvCfg.source_to_connect_to = source;
    recvCfg.color_format = NDIlib_recv_color_format_BGRX_BGRA;
    recvCfg.bandwidth = NDIlib_recv_bandwidth_lowest;  // video only
    recvCfg.allow_video_fields = false;
    recvCfg.p_ndi_recv_name = "OBS Remote";

    NDIlib_recv_instance_t recv = NDIlib_recv_create_v3(&recvCfg);
    if (!recv) {
        LOGE("NDIlib_recv_create_v3 failed");
        delete state;
        return 0;
    }

    state->recv = recv;
    state->running = true;
    // Explicit connect: some NDI builds don't act on source_to_connect_to alone.
    NDIlib_recv_connect(recv, &source);
    const char* connName = nullptr;
    const bool named = NDIlib_recv_get_source_name(recv, &connName, 2000);
    LOGI("NDI receiver started (connections=%d, named=%d, source=%s)",
         NDIlib_recv_get_no_connections(recv), named ? 1 : 0,
         (named && connName) ? connName : "(none)");
    return reinterpret_cast<jlong>(state);
}

JNIEXPORT jint JNICALL
Java_com_wolfplayz_obsremote_preview_NdiPreviewEngine_nativeFetch(
    JNIEnv *env, jobject /*this*/, jlong handle, jobject jBuffer, jint capacity,
    jintArray jOutWh) {

    auto *state = reinterpret_cast<ReceiverState *>(handle);
    if (!state || !state->recv) return 0;

    if (!state->loggedFetch) {
        state->loggedFetch = true;
        LOGI("First nativeFetch call");
    }
    // Periodic health log: NDI video is UDP, so a silent receiver usually means
    // the control connection never established or media can't traverse NAT.
    if (++state->fetchCount % 100 == 0) {
        LOGI("fetch #%d connections=%d", state->fetchCount,
             NDIlib_recv_get_no_connections(state->recv));
    }

    NDIlib_video_frame_v2_t frame{};
    const bool got = NDIlib_recv_capture_v2(state->recv, &frame, nullptr, nullptr, 100);
    if (!got || !frame.p_data || frame.xres <= 0 || frame.yres <= 0) {
        if (got) NDIlib_recv_free_video_v2(state->recv, &frame);
        return 0;
    }
    if (!state->loggedFrame) {
        state->loggedFrame = true;
        LOGI("First NDI frame: %dx%d fourcc=0x%x stride=%d",
             frame.xres, frame.yres, (unsigned)frame.FourCC, frame.line_stride_in_bytes);
    }

    const int needed = frame.xres * frame.yres * 4;
    if (jBuffer == nullptr || capacity < needed) {
        NDIlib_recv_free_video_v2(state->recv, &frame);
        return -needed;  // tell Kotlin how big a buffer to allocate
    }

    void *dstPtr = env->GetDirectBufferAddress(jBuffer);
    if (!dstPtr) {
        NDIlib_recv_free_video_v2(state->recv, &frame);
        return 0;
    }

    auto *dst = static_cast<uint8_t *>(dstPtr);
    const auto *src = frame.p_data;
    const int stride = frame.line_stride_in_bytes;
    const int rowBytes = frame.xres * 4;

    // We request BGRX/BGRA from NDI; Android bitmaps read bytes as R,G,B,A.
    // Swap R and B per pixel while copying so colors come out correct.
    const bool bgrx = frame.FourCC == NDIlib_FourCC_type_BGRX ||
                      frame.FourCC == NDIlib_FourCC_type_BGRA;

    for (int y = 0; y < frame.yres; ++y) {
        // Handle both top-down (positive) and bottom-up (negative) strides.
        const uint8_t *row = stride >= 0
                                 ? src + static_cast<size_t>(y) * stride
                                 : src + static_cast<size_t>(frame.yres - 1 - y) * (-stride);
        uint8_t *dstRow = dst + static_cast<size_t>(y) * rowBytes;
        if (bgrx) {
            for (int x = 0; x < rowBytes; x += 4) {
                dstRow[x] = row[x + 2];      // R
                dstRow[x + 1] = row[x + 1];  // G
                dstRow[x + 2] = row[x];      // B
                dstRow[x + 3] = row[x + 3];  // A/X
            }
        } else {
            std::memcpy(dstRow, row, rowBytes);
        }
    }

    jint wh[2] = {frame.xres, frame.yres};
    env->SetIntArrayRegion(jOutWh, 0, 2, wh);

    NDIlib_recv_free_video_v2(state->recv, &frame);
    return 1;
}

JNIEXPORT void JNICALL
Java_com_wolfplayz_obsremote_preview_NdiPreviewEngine_nativeStop(
    JNIEnv * /*env*/, jobject /*this*/, jlong handle) {
    auto *state = reinterpret_cast<ReceiverState *>(handle);
    if (!state) return;
    state->running = false;
    if (state->recv) {
        NDIlib_recv_destroy(state->recv);
        state->recv = nullptr;
    }
    delete state;
}

}  // extern "C"
