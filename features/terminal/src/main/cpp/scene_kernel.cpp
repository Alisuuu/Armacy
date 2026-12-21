#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

namespace {

constexpr int kMaxTriangles = 32768;
constexpr int kTwoSided = 1;
constexpr int kFog = 2;
constexpr int kOwnOrder = 4;

inline int32_t clampChannel(float v) {
    int iv = static_cast<int>(v + 0.5f);
    if (iv < 0) return 0;
    if (iv > 255) return 255;
    return iv;
}

inline float clamp01(float v) {
    if (v < 0.0f) return 0.0f;
    if (v > 1.0f) return 1.0f;
    return v;
}

struct SceneHandle {
    int n = 0;
    std::vector<float> px, py, pz;
    std::vector<float> sxy, uv, depth;
    std::vector<int32_t> cols, tex;
    std::vector<uint64_t> keys;
    std::vector<int32_t> order;
    std::vector<float> outV, outT;
    std::vector<int32_t> outC, outB;
    std::vector<float> inPts, inFn, inCn, inUvs, inPlanes;
    std::vector<int32_t> inTris, inCi, inPal, inNodes;

    void ensureTriCapacity(int cap) {
        if (static_cast<int>(depth.size()) >= cap) return;
        int next = std::max(cap, std::max(256, static_cast<int>(depth.size()) * 2));
        sxy.resize(static_cast<size_t>(6) * next);
        uv.resize(static_cast<size_t>(6) * next);
        cols.resize(static_cast<size_t>(3) * next);
        depth.resize(next);
        tex.resize(next);
    }

    bool stage(const float* src, int a, int b, int c, int texIndex, float focal, float w, float h, float tw, float th) {
        if (n >= kMaxTriangles) return false;
        ensureTriCapacity(n + 1);
        const int idx[3] = {a, b, c};
        const float halfW = w * 0.5f;
        const float halfH = h * 0.5f;
        for (int k = 0; k < 3; ++k) {
            const int o = 9 * idx[k];
            const float z = src[o + 2];
            const float s = focal / (z != 0.0f ? z : 1e-6f);
            sxy[6 * n + 2 * k] = halfW + src[o] * s;
            sxy[6 * n + 2 * k + 1] = halfH - src[o + 1] * s;
            const int32_t ca = clampChannel(src[o + 6]);
            const int32_t cr = clampChannel(src[o + 3]);
            const int32_t cg = clampChannel(src[o + 4]);
            const int32_t cb = clampChannel(src[o + 5]);
            cols[3 * n + k] = (ca << 24) | (cr << 16) | (cg << 8) | cb;
            uv[6 * n + 2 * k] = src[o + 7] * tw;
            uv[6 * n + 2 * k + 1] = src[o + 8] * th;
        }
        depth[n] = (src[9 * a + 2] + src[9 * b + 2] + src[9 * c + 2]) / 3.0f;
        tex[n] = texIndex;
        ++n;
        return true;
    }
};

void bspWalk(
    const float* planes,
    int planeCount,
    const int32_t* nodes,
    int nodeCount,
    int triangles,
    float ex,
    float ey,
    float ez,
    std::vector<int32_t>& out
) {
    if (nodeCount <= 0 || planeCount <= 0 || triangles <= 0) return;
    std::vector<int32_t> stack;
    stack.reserve(static_cast<size_t>(nodeCount) * 2u);
    stack.push_back(0);
    const size_t maxOut = static_cast<size_t>(triangles);
    const size_t maxSteps = static_cast<size_t>(nodeCount) * 4u + 16u;
    size_t steps = 0;

    while (!stack.empty() && out.size() < maxOut && steps++ < maxSteps) {
        const int32_t node = stack.back();
        stack.pop_back();
        if (node < 0) {
            const int32_t mNode = -1 - node;
            if (mNode < 0 || mNode >= nodeCount) continue;
            const int m = 4 * mNode;
            const int32_t start = nodes[m + 2];
            const int32_t count = nodes[m + 3];
            for (int32_t i = 0; i < count && out.size() < maxOut; ++i) {
                const int32_t tri = start + i;
                if (tri >= 0 && tri < triangles) {
                    out.push_back(tri);
                }
            }
            continue;
        }
        if (node >= nodeCount || node >= planeCount) continue;
        const int o = 4 * node;
        const bool inFront = (planes[o] * ex + planes[o + 1] * ey + planes[o + 2] * ez - planes[o + 3]) > 0.0f;
        const int32_t nearChild = inFront ? nodes[o] : nodes[o + 1];
        const int32_t farChild = inFront ? nodes[o + 1] : nodes[o];
        if (nearChild >= 0 && nearChild < nodeCount) stack.push_back(nearChild);
        stack.push_back(-1 - node);
        if (farChild >= 0 && farChild < nodeCount) stack.push_back(farChild);
    }
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_dev_omalauncher_widgets_render_NativeKernel_nativeCreate(JNIEnv*, jclass) {
    return reinterpret_cast<jlong>(new SceneHandle());
}

JNIEXPORT void JNICALL
Java_dev_omalauncher_widgets_render_NativeKernel_nativeDestroy(JNIEnv*, jclass, jlong ptr) {
    delete reinterpret_cast<SceneHandle*>(ptr);
}

JNIEXPORT void JNICALL
Java_dev_omalauncher_widgets_render_NativeKernel_nativeReset(JNIEnv*, jclass, jlong ptr) {
    auto* h = reinterpret_cast<SceneHandle*>(ptr);
    if (h) h->n = 0;
}

JNIEXPORT jint JNICALL
Java_dev_omalauncher_widgets_render_NativeKernel_nativeAdd(
    JNIEnv* env, jclass, jlong ptr, jfloatArray vArr, jint color, jint flags, jint texIndex,
    jint triangles, jfloatArray ptsArr, jintArray trisArr, jfloatArray fnArr, jfloatArray cnArr,
    jfloatArray uvsArr, jintArray ciArr, jintArray palArr, jfloatArray planesArr, jintArray nodesArr,
    jfloat ex, jfloat ey, jfloat ez) {
    auto* sc = reinterpret_cast<SceneHandle*>(ptr);
    if (!sc || triangles <= 0) return sc ? sc->n : 0;

    jfloat v[38];
    env->GetFloatArrayRegion(vArr, 0, 38, v);

    const float c00 = v[0], c01 = v[1], c02 = v[2];
    const float c10 = v[3], c11 = v[4], c12 = v[5];
    const float c20 = v[6], c21 = v[7], c22 = v[8];
    const float ox = v[9], oy = v[10], oz = v[11];
    const float n00 = v[12], n01 = v[13], n02 = v[14];
    const float n10 = v[15], n11 = v[16], n12 = v[17];
    const float n20 = v[18], n21 = v[19], n22 = v[20];
    const float nearZ = v[21], farZ = v[22], tx = v[23], ty = v[24];
    const float focal = v[25], w = v[26], h = v[27];
    const float lx = v[28], ly = v[29], lz = v[30], amb = v[31];
    const float fogFrom = v[32], fogR = v[33], fogG = v[34], fogB = v[35];
    const float tw = v[36], th = v[37];

    const bool twoSided = (flags & kTwoSided) != 0;
    const bool fog = (flags & kFog) != 0;
    const bool useBsp = (flags & kOwnOrder) != 0 && planesArr != nullptr && nodesArr != nullptr;

    const jsize ptLen = env->GetArrayLength(ptsArr);
    const int count = ptLen / 3;
    if (static_cast<int>(sc->px.size()) < count) {
        sc->px.resize(count);
        sc->py.resize(count);
        sc->pz.resize(count);
    }
    if (ptLen > 0) {
        if (static_cast<jsize>(sc->inPts.size()) < ptLen) sc->inPts.resize(ptLen);
        env->GetFloatArrayRegion(ptsArr, 0, ptLen, sc->inPts.data());
        const float* pts = sc->inPts.data();
        for (int i = 0; i < count; ++i) {
            const float x = pts[3 * i], y = pts[3 * i + 1], z = pts[3 * i + 2];
            sc->px[i] = c00 * x + c01 * y + c02 * z + ox;
            sc->py[i] = c10 * x + c11 * y + c12 * z + oy;
            sc->pz[i] = c20 * x + c21 * y + c22 * z + oz;
        }
    }

    if (useBsp) {
        sc->order.clear();
        sc->order.reserve(triangles);
        const jsize planesLen = env->GetArrayLength(planesArr);
        const jsize nodesLen = env->GetArrayLength(nodesArr);
        const int planeCount = planesLen / 4;
        const int nodeCount = nodesLen / 4;
        if (nodeCount > 0 && planeCount > 0) {
            if (static_cast<jsize>(sc->inPlanes.size()) < planesLen) sc->inPlanes.resize(planesLen);
            if (static_cast<jsize>(sc->inNodes.size()) < nodesLen) sc->inNodes.resize(nodesLen);
            env->GetFloatArrayRegion(planesArr, 0, planesLen, sc->inPlanes.data());
            env->GetIntArrayRegion(nodesArr, 0, nodesLen, sc->inNodes.data());
            bspWalk(sc->inPlanes.data(), planeCount, sc->inNodes.data(), nodeCount, triangles, ex, ey, ez, sc->order);
        }
    }

    const jsize trisLen = env->GetArrayLength(trisArr);
    const jsize fnLen = env->GetArrayLength(fnArr);
    if (trisLen < 3 * triangles || fnLen < 3 * triangles) return sc->n;
    if (static_cast<jsize>(sc->inTris.size()) < trisLen) sc->inTris.resize(trisLen);
    if (static_cast<jsize>(sc->inFn.size()) < fnLen) sc->inFn.resize(fnLen);
    env->GetIntArrayRegion(trisArr, 0, trisLen, sc->inTris.data());
    env->GetFloatArrayRegion(fnArr, 0, fnLen, sc->inFn.data());
    const int32_t* tris = sc->inTris.data();
    const float* fn = sc->inFn.data();

    const float* cn = nullptr;
    if (cnArr) {
        const jsize cnLen = env->GetArrayLength(cnArr);
        if (cnLen >= 9 * triangles) {
            if (static_cast<jsize>(sc->inCn.size()) < cnLen) sc->inCn.resize(cnLen);
            env->GetFloatArrayRegion(cnArr, 0, cnLen, sc->inCn.data());
            cn = sc->inCn.data();
        }
    }
    const float* uvs = nullptr;
    if (uvsArr) {
        const jsize uvsLen = env->GetArrayLength(uvsArr);
        if (uvsLen >= 6 * triangles) {
            if (static_cast<jsize>(sc->inUvs.size()) < uvsLen) sc->inUvs.resize(uvsLen);
            env->GetFloatArrayRegion(uvsArr, 0, uvsLen, sc->inUvs.data());
            uvs = sc->inUvs.data();
        }
    }
    const int32_t* ci = nullptr;
    if (ciArr) {
        const jsize ciLen = env->GetArrayLength(ciArr);
        if (ciLen >= triangles) {
            if (static_cast<jsize>(sc->inCi.size()) < ciLen) sc->inCi.resize(ciLen);
            env->GetIntArrayRegion(ciArr, 0, ciLen, sc->inCi.data());
            ci = sc->inCi.data();
        }
    }
    const int32_t* pal = nullptr;
    const int palLen = palArr ? env->GetArrayLength(palArr) : 0;
    if (palArr && palLen > 0) {
        if (static_cast<jsize>(sc->inPal.size()) < palLen) sc->inPal.resize(palLen);
        env->GetIntArrayRegion(palArr, 0, palLen, sc->inPal.data());
        pal = sc->inPal.data();
    }

    float corner[27] = {};
    float poly[36] = {};
    const int first = sc->n;
    bool ok = true;

    const int iterCount = useBsp ? static_cast<int>(sc->order.size()) : triangles;
    for (int q = 0; q < iterCount && ok; ++q) {
        const int t = useBsp ? sc->order[q] : q;
        if (t < 0 || t >= triangles) continue;
        const int a = tris[3 * t], b = tris[3 * t + 1], c = tris[3 * t + 2];
        if (a < 0 || a >= count || b < 0 || b >= count || c < 0 || c >= count) continue;
        const float da = sc->pz[a], db = sc->pz[b], dc = sc->pz[c];
        if (da < nearZ && db < nearZ && dc < nearZ) continue;
        if (da > farZ && db > farZ && dc > farZ) continue;
        if (sc->px[a] > tx * da && sc->px[b] > tx * db && sc->px[c] > tx * dc) continue;
        if (-sc->px[a] > tx * da && -sc->px[b] > tx * db && -sc->px[c] > tx * dc) continue;
        if (sc->py[a] > ty * da && sc->py[b] > ty * db && sc->py[c] > ty * dc) continue;
        if (-sc->py[a] > ty * da && -sc->py[b] > ty * db && -sc->py[c] > ty * dc) continue;

        float fx = n00 * fn[3 * t] + n01 * fn[3 * t + 1] + n02 * fn[3 * t + 2];
        float fy = n10 * fn[3 * t] + n11 * fn[3 * t + 1] + n12 * fn[3 * t + 2];
        float fz = n20 * fn[3 * t] + n21 * fn[3 * t + 1] + n22 * fn[3 * t + 2];
        const bool back = (fx * sc->px[a] + fy * sc->py[a] + fz * sc->pz[a]) >= 0.0f;
        if (back && !twoSided) continue;
        const float flip = back ? -1.0f : 1.0f;

        const int pi = ci ? ci[t] : -1;
        const uint32_t base = static_cast<uint32_t>((pi >= 0 && pal && pi < palLen) ? pal[pi] : color);
        const float alpha = static_cast<float>((base >> 24) & 0xff);
        const float br = static_cast<float>((base >> 16) & 0xff);
        const float bg = static_cast<float>((base >> 8) & 0xff);
        const float bb = static_cast<float>(base & 0xff);

        float light = 0.0f;
        if (!cn) {
            const float l = std::sqrt(fx * fx + fy * fy + fz * fz);
            const float inv = (l > 0.0f) ? (flip / l) : flip;
            fx *= inv; fy *= inv; fz *= inv;
            const float dot = fx * lx + fy * ly + fz * lz;
            light = amb + (1.0f - amb) * (dot > 0.0f ? dot : 0.0f);
        }

        for (int k = 0; k < 3; ++k) {
            const int p = tris[3 * t + k];
            const int o = 9 * k;
            corner[o] = sc->px[p];
            corner[o + 1] = sc->py[p];
            corner[o + 2] = sc->pz[p];
            float lit = light;
            if (cn) {
                const int j = 9 * t + 3 * k;
                const float nx = n00 * cn[j] + n01 * cn[j + 1] + n02 * cn[j + 2];
                const float ny = n10 * cn[j] + n11 * cn[j + 1] + n12 * cn[j + 2];
                const float nz = n20 * cn[j] + n21 * cn[j + 1] + n22 * cn[j + 2];
                const float l = std::sqrt(nx * nx + ny * ny + nz * nz);
                const float inv = (l > 0.0f) ? (flip / l) : flip;
                const float dot = (nx * lx + ny * ly + nz * lz) * inv;
                lit = amb + (1.0f - amb) * (dot > 0.0f ? dot : 0.0f);
            }
            float rr = br * lit, gg = bg * lit, bl = bb * lit;
            if (fog) {
                const float f = clamp01((sc->pz[p] - fogFrom) / (farZ - fogFrom));
                rr += (fogR - rr) * f;
                gg += (fogG - gg) * f;
                bl += (fogB - bl) * f;
            }
            corner[o + 3] = rr;
            corner[o + 4] = gg;
            corner[o + 5] = bl;
            corner[o + 6] = alpha;
            if (uvs && texIndex >= 0) {
                corner[o + 7] = uvs[6 * t + 2 * k];
                corner[o + 8] = uvs[6 * t + 2 * k + 1];
            } else {
                corner[o + 7] = 0.0f;
                corner[o + 8] = 0.0f;
            }
        }

        if (da >= nearZ && db >= nearZ && dc >= nearZ) {
            ok = sc->stage(corner, 0, 1, 2, texIndex, focal, w, h, tw, th);
        } else {
            int m = 0;
            for (int k = 0; k < 3; ++k) {
                const int i = 9 * k;
                const int j = 9 * ((k + 1) % 3);
                const bool ina = corner[i + 2] >= nearZ;
                const bool inb = corner[j + 2] >= nearZ;
                if (ina) {
                    std::memcpy(&poly[9 * m], &corner[i], 9 * sizeof(float));
                    ++m;
                }
                if (ina != inb) {
                    const float s = (nearZ - corner[i + 2]) / (corner[j + 2] - corner[i + 2]);
                    for (int u = 0; u < 9; ++u) poly[9 * m + u] = corner[i + u] + (corner[j + u] - corner[i + u]) * s;
                    ++m;
                }
            }
            if (m >= 3 && ok) ok = sc->stage(poly, 0, 1, 2, texIndex, focal, w, h, tw, th);
            if (m == 4 && ok) ok = sc->stage(poly, 0, 2, 3, texIndex, focal, w, h, tw, th);
        }
    }

    if (useBsp && sc->n - first > 1) {
        std::sort(sc->depth.begin() + first, sc->depth.begin() + sc->n);
        std::reverse(sc->depth.begin() + first, sc->depth.begin() + sc->n);
    }

    return ok ? sc->n : -1;
}

JNIEXPORT jint JNICALL
Java_dev_omalauncher_widgets_render_NativeKernel_nativeFinish(
    JNIEnv* env, jclass, jlong ptr, jfloatArray vertsArr, jfloatArray texsArr,
    jintArray colorsArr, jintArray batchesArr) {
    auto* sc = reinterpret_cast<SceneHandle*>(ptr);
    if (!sc || sc->n <= 0) return 0;

    const int n = sc->n;
    if (static_cast<int>(sc->keys.size()) < n) sc->keys.resize(n);
    for (int i = 0; i < n; ++i) {
        uint32_t dbits = 0;
        std::memcpy(&dbits, &sc->depth[i], sizeof(uint32_t));
        sc->keys[i] = (static_cast<uint64_t>(dbits) << 32) | static_cast<uint32_t>(n - i);
    }
    std::sort(sc->keys.begin(), sc->keys.begin() + n);

    if (static_cast<int>(sc->outV.size()) < 6 * n) sc->outV.resize(static_cast<size_t>(6) * n);
    if (static_cast<int>(sc->outT.size()) < 6 * n) sc->outT.resize(static_cast<size_t>(6) * n);
    if (static_cast<int>(sc->outC.size()) < 3 * n) sc->outC.resize(static_cast<size_t>(3) * n);
    sc->outB.clear();
    sc->outB.reserve(48);

    int last = INT32_MIN;
    int runs = 0;
    for (int k = 0; k < n; ++k) {
        const int i = n - static_cast<int>(sc->keys[n - 1 - k] & 0xffffffffULL);
        std::memcpy(&sc->outV[6 * k], &sc->sxy[6 * i], 6 * sizeof(float));
        std::memcpy(&sc->outT[6 * k], &sc->uv[6 * i], 6 * sizeof(float));
        std::memcpy(&sc->outC[3 * k], &sc->cols[3 * i], 3 * sizeof(int32_t));
        if (sc->tex[i] != last) {
            sc->outB.push_back(k);
            sc->outB.push_back(0);
            sc->outB.push_back(sc->tex[i]);
            ++runs;
            last = sc->tex[i];
        }
        sc->outB[3 * (runs - 1) + 1]++;
    }

    env->SetFloatArrayRegion(vertsArr, 0, 6 * n, sc->outV.data());
    env->SetFloatArrayRegion(texsArr, 0, 6 * n, sc->outT.data());
    env->SetIntArrayRegion(colorsArr, 0, 3 * n, sc->outC.data());

    const jsize batchCap = env->GetArrayLength(batchesArr);
    if (3 * runs <= batchCap) {
        env->SetIntArrayRegion(batchesArr, 0, 3 * runs, sc->outB.data());
    }
    return runs;
}

}  // extern "C"
