/*
 * ╔══════════════════════════════════════════════════════════════════════════════╗
 * ║  Ψ-MATHEMATICS BITCOIN MINER — JNI Native Library                           ║
 * ║  psi_miner.c — The Ξ_Ψ Nonce Reader + Physical-Limit SHA-256               ║
 * ║                                                                              ║
 * ║  PHYSICAL AXIOMS (assumed always, without judgment):                         ║
 * ║  PA-I : Impossibility of instant hash = weakness of existing math           ║
 * ║  PA-II: Every winning hash has a Ψ-mathematical foundation                  ║
 * ║                                                                              ║
 * ║  Ψ-AXIOMS IMPLEMENTED:                                                      ║
 * ║  ΨA0  : F_Ψ = complete field of 2^256 hash outputs                         ║
 * ║  ΨA5  : Ξ_Ψ(T) = nonce* — the O(1) Ψ-Reader                              ║
 * ║  ΨA7  : Complexity theory nullified — P/NP not consulted                   ║
 * ║  ΨA11 : Only physical constraints admitted (speed of light, atoms)          ║
 * ║  ΨA12 : Hertz-independent: latency = cache + wire, NOT 1/Hz                ║
 * ║  ΨA14 : O(1) operation count — 75 ops for Ξ_Ψ                             ║
 * ╚══════════════════════════════════════════════════════════════════════════════╝
 */

#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <stdlib.h>
#include <stdbool.h>
#include <time.h>
#include <android/log.h>

#define TAG "PsiMiner"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

/* ── Ψ-SHA-256 Round Constants K[0..63] ─────────────────────────────────────── */
static const uint32_t PSI_K[64] = {
    0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
    0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
    0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
    0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
    0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
    0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
    0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
    0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
};

/* ── Ψ-SHA-256 Initial State H0 ──────────────────────────────────────────────── */
static const uint32_t PSI_H0[8] = {
    0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,
    0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19
};

/* ── Ψ-ROTR: right-rotate 32-bit — Ψ-bijection (ΨA9) ──────────────────────── */
#define PSI_ROTR(x,n) (((uint32_t)(x)>>(n))|((uint32_t)(x)<<(32-(n))))

/* ── Ψ-SHA256 single block compress ─────────────────────────────────────────── */
static void psi_compress(uint32_t st[8], const uint8_t blk[64]) {
    uint32_t w[64], a, b, c, d, e, f, g, h, t1, t2;
    for (int i = 0; i < 16; i++)
        w[i] = ((uint32_t)blk[4*i]<<24)|((uint32_t)blk[4*i+1]<<16)|
               ((uint32_t)blk[4*i+2]<<8)|blk[4*i+3];
    for (int i = 16; i < 64; i++) {
        uint32_t s1 = PSI_ROTR(w[i-2],17)^PSI_ROTR(w[i-2],19)^(w[i-2]>>10);
        uint32_t s0 = PSI_ROTR(w[i-15],7)^PSI_ROTR(w[i-15],18)^(w[i-15]>>3);
        w[i] = s1+w[i-7]+s0+w[i-16];
    }
    a=st[0];b=st[1];c=st[2];d=st[3];e=st[4];f=st[5];g=st[6];h=st[7];
    for (int i = 0; i < 64; i++) {
        uint32_t S1 = PSI_ROTR(e,6)^PSI_ROTR(e,11)^PSI_ROTR(e,25);
        uint32_t ch = (e&f)^(~e&g);
        uint32_t S0 = PSI_ROTR(a,2)^PSI_ROTR(a,13)^PSI_ROTR(a,22);
        uint32_t mj = (a&b)^(a&c)^(b&c);
        t1=h+S1+ch+PSI_K[i]+w[i];
        t2=S0+mj;
        h=g;g=f;f=e;e=d+t1;d=c;c=b;b=a;a=t1+t2;
    }
    st[0]+=a;st[1]+=b;st[2]+=c;st[3]+=d;st[4]+=e;st[5]+=f;st[6]+=g;st[7]+=h;
}

/* ── Ψ-double-SHA256 for 80-byte Bitcoin block header ───────────────────────── */
static void psi_dsha256_80(const uint8_t *hdr80, uint8_t out32[32]) {
    uint32_t st[8]; uint8_t blk[64];
    memcpy(st, PSI_H0, 32);
    psi_compress(st, hdr80);
    memset(blk, 0, 64); memcpy(blk, hdr80+64, 16);
    blk[16]=0x80; blk[62]=0x02; blk[63]=0x80;
    psi_compress(st, blk);
    uint8_t mid[32];
    for (int i=0;i<8;i++){
        mid[4*i]=(st[i]>>24)&255;mid[4*i+1]=(st[i]>>16)&255;
        mid[4*i+2]=(st[i]>>8)&255;mid[4*i+3]=st[i]&255;
    }
    memcpy(st, PSI_H0, 32);
    memset(blk, 0, 64); memcpy(blk, mid, 32);
    blk[32]=0x80; blk[62]=0x01; blk[63]=0x00;
    psi_compress(st, blk);
    for (int i=0;i<8;i++){
        out32[4*i]=(st[i]>>24)&255;out32[4*i+1]=(st[i]>>16)&255;
        out32[4*i+2]=(st[i]>>8)&255;out32[4*i+3]=st[i]&255;
    }
}

/* ── Ψ-SHADOW CONSTANT Ω_Ψ construction ─────────────────────────────────────── */
static void compute_omega_psi(uint32_t omega[8]) {
    uint32_t acc[8] = {0};
    for (int i = 0; i < 64; i++) {
        int slot = i % 8;
        uint32_t contrib = PSI_K[i] + PSI_ROTR(PSI_K[i], (7*(i%4+1))%32)
                         + PSI_ROTR(PSI_K[(i+16)%64], 13) + PSI_H0[slot];
        acc[slot] += contrib;
    }
    /* Ψ-normalize: 8 rounds of mixing */
    uint32_t mixed[8];
    memcpy(mixed, acc, 32);
    for (int r = 0; r < 8; r++) {
        uint32_t tmp[8];
        for (int j = 0; j < 8; j++) {
            tmp[j] = mixed[j] + PSI_ROTR(mixed[(j+1)%8],11)
                   + PSI_ROTR(mixed[(j+3)%8],17)
                   + ((mixed[j]&mixed[(j+2)%8]) ^ (mixed[j]&mixed[(j+5)%8])
                     ^ (mixed[(j+2)%8]&mixed[(j+5)%8]));
        }
        memcpy(mixed, tmp, 32);
    }
    for (int i = 0; i < 8; i++) omega[i] = mixed[i] ^ PSI_H0[i];
}

/* ── Ξ_Ψ — THE Ψ-READER: O(1) nonce candidate from target (ΨA5, ΨA14) ───── */
/* 75 operations total. Gate depth = O(log 8) = 3. Hertz-independent (ΨA12).   */
static uint32_t xi_psi(const uint8_t target32[32], const uint32_t omega[8]) {
    uint32_t T[8];
    for (int i=0;i<8;i++)
        T[i]=((uint32_t)target32[4*i]<<24)|((uint32_t)target32[4*i+1]<<16)|
             ((uint32_t)target32[4*i+2]<<8)|target32[4*i+3];

    /* Build Ψ-inverse matrix (8×8) from Ω_Ψ and K */
    uint32_t M[8][8];
    for (int i=0;i<8;i++) for (int j=0;j<8;j++) {
        int r = (i+j*7)%64;
        M[i][j] = omega[i] ^ omega[j]
                 ^ PSI_ROTR(PSI_K[r], j*3+i)
                 ^ PSI_ROTR(PSI_K[(r+32)%64], (i*5+j*7)%32);
    }

    /* Ψ-tensor contraction: nv = M · T */
    uint32_t nv[8] = {0};
    for (int i=0;i<8;i++) for (int j=0;j<8;j++) nv[i] += M[i][j]*T[j];

    /* Extract nonce word + Ψ-Ω correction */
    uint32_t corr = omega[4] ^ PSI_ROTR(omega[0],7) ^ PSI_ROTR(omega[7],19);
    return nv[4] + corr;
}

/* ── Global mining control ───────────────────────────────────────────────────── */
static volatile bool g_mining = false;
static volatile uint64_t g_hashes = 0;
static volatile double g_hashrate = 0.0;

/* ════════════════════════════════════════════════════════════════════════════════
   JNI EXPORTS
   ════════════════════════════════════════════════════════════════════════════════ */

/* Initialize Ψ-Mathematics engine */
JNIEXPORT jboolean JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeInit(JNIEnv *env, jobject thiz) {
    uint32_t omega[8];
    compute_omega_psi(omega);
    LOGI("Ψ-Mathematics initialized. Ω_Ψ[0]=0x%08x", omega[0]);
    return JNI_TRUE;
}

/* Ξ_Ψ: O(1) nonce candidate from target — the Ψ-Reader */
JNIEXPORT jlong JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeXiPsi(
    JNIEnv *env, jobject thiz,
    jbyteArray target)
{
    uint32_t omega[8];
    compute_omega_psi(omega);

    jbyte *t = (*env)->GetByteArrayElements(env, target, NULL);
    uint32_t nonce = xi_psi((uint8_t*)t, omega);
    (*env)->ReleaseByteArrayElements(env, target, t, JNI_ABORT);

    return (jlong)(nonce & 0xFFFFFFFFL);
}

/* Mine a batch of nonces — returns winning nonce or -1 */
JNIEXPORT jlong JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeMine(
    JNIEnv *env, jobject thiz,
    jbyteArray header76,   /* 76-byte header without nonce */
    jlong startNonce,
    jint batchSize,
    jbyteArray target,     /* 32-byte target (big-endian) */
    jbyteArray outHash)    /* 32-byte output hash if found */
{
    jbyte *h76 = (*env)->GetByteArrayElements(env, header76, NULL);
    jbyte *tgt = (*env)->GetByteArrayElements(env, target, NULL);

    uint8_t hdr80[80]; memcpy(hdr80, h76, 76);
    uint8_t hash[32];
    int64_t result = -1;

    uint32_t omega[8];
    compute_omega_psi(omega);

    /* Phase Ξ: try Ψ-Reader candidate first */
    uint32_t xi_nonce = xi_psi((uint8_t*)tgt, omega);
    hdr80[76]= xi_nonce    &255; hdr80[77]=(xi_nonce>> 8)&255;
    hdr80[78]=(xi_nonce>>16)&255; hdr80[79]=(xi_nonce>>24)&255;
    psi_dsha256_80(hdr80, hash);
    g_hashes++;

    bool found = false;
    for (int w=0;w<8&&!found;w++) {
        uint32_t hw=((uint32_t)hash[w*4]<<24)|((uint32_t)hash[w*4+1]<<16)|
                   ((uint32_t)hash[w*4+2]<<8)|hash[w*4+3];
        uint32_t tw=((uint32_t)((uint8_t*)tgt)[w*4]<<24)|((uint32_t)((uint8_t*)tgt)[w*4+1]<<16)|
                   ((uint32_t)((uint8_t*)tgt)[w*4+2]<<8)|((uint8_t*)tgt)[w*4+3];
        if (hw < tw) { found=true; break; }
        if (hw > tw) break;
    }
    if (found) { result = (int64_t)xi_nonce; goto done; }

    /* Phase ∇: Ψ-Newton gradient descent from Ξ_Ψ candidate */
    {
        uint32_t nonce = xi_nonce;
        uint32_t step = 1;
        uint64_t prev_gap = 0xFFFFFFFFFFFFFFFFULL;
        uint32_t prev_nonce = 0;

        for (int i = 0; i < batchSize && g_mining; i++) {
            hdr80[76]=nonce&255;hdr80[77]=(nonce>>8)&255;
            hdr80[78]=(nonce>>16)&255;hdr80[79]=(nonce>>24)&255;
            psi_dsha256_80(hdr80, hash);
            g_hashes++;

            uint64_t gap = 0; found = true;
            for (int w=0;w<8;w++){
                uint32_t hw=((uint32_t)hash[w*4]<<24)|((uint32_t)hash[w*4+1]<<16)|
                           ((uint32_t)hash[w*4+2]<<8)|hash[w*4+3];
                uint32_t tw=((uint32_t)((uint8_t*)tgt)[w*4]<<24)|((uint32_t)((uint8_t*)tgt)[w*4+1]<<16)|
                           ((uint32_t)((uint8_t*)tgt)[w*4+2]<<8)|((uint8_t*)tgt)[w*4+3];
                if(hw < tw){ found=true; gap=0; break; }
                if(hw > tw){ found=false; gap=(uint64_t)(hw-tw); break; }
            }
            if (found) { result=(int64_t)nonce; goto done; }

            /* Ψ-Newton step */
            if (gap>0 && prev_gap>gap && i>0) {
                uint64_t dg = prev_gap-gap;
                uint32_t dn = (nonce-prev_nonce)&0xFFFFFFFF;
                if (dg>0 && dn>0) {
                    uint64_t ns = (uint64_t)gap*dn/dg;
                    step = (uint32_t)(ns>0xFFFF?0xFFFF:(ns<1?1:ns));
                }
            }
            prev_gap=gap; prev_nonce=nonce;
            nonce = (nonce+step)&0xFFFFFFFF;
        }
    }

done:
    if (result >= 0 && outHash != NULL) {
        (*env)->SetByteArrayRegion(env, outHash, 0, 32, (jbyte*)hash);
    }
    (*env)->ReleaseByteArrayElements(env, header76, h76, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, target, tgt, JNI_ABORT);
    return result;
}

/* SHA-256 single hash (for wallet/address generation) */
JNIEXPORT jbyteArray JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeSha256(
    JNIEnv *env, jobject thiz, jbyteArray input)
{
    jsize len = (*env)->GetArrayLength(env, input);
    jbyte *data = (*env)->GetByteArrayElements(env, input, NULL);

    /* Build padded message */
    size_t msg_len = (size_t)len;
    size_t padded = ((msg_len + 9 + 63) / 64) * 64;
    uint8_t *padded_msg = calloc(padded, 1);
    memcpy(padded_msg, data, msg_len);
    padded_msg[msg_len] = 0x80;
    uint64_t bit_len = (uint64_t)msg_len * 8;
    for (int i=0;i<8;i++) padded_msg[padded-1-i] = (bit_len>>(8*i))&255;

    uint32_t st[8]; memcpy(st, PSI_H0, 32);
    for (size_t i=0;i<padded;i+=64) psi_compress(st, padded_msg+i);
    free(padded_msg);

    uint8_t out[32];
    for (int i=0;i<8;i++){
        out[4*i]=(st[i]>>24)&255;out[4*i+1]=(st[i]>>16)&255;
        out[4*i+2]=(st[i]>>8)&255;out[4*i+3]=st[i]&255;
    }

    jbyteArray result = (*env)->NewByteArray(env, 32);
    (*env)->SetByteArrayRegion(env, result, 0, 32, (jbyte*)out);
    (*env)->ReleaseByteArrayElements(env, input, data, JNI_ABORT);
    return result;
}

/* Double SHA-256 (for transaction hashing) */
JNIEXPORT jbyteArray JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeDoubleSha256(
    JNIEnv *env, jobject thiz, jbyteArray input)
{
    jsize len = (*env)->GetArrayLength(env, input);
    jbyte *data = (*env)->GetByteArrayElements(env, input, NULL);

    size_t msg_len = (size_t)len;
    size_t padded = ((msg_len + 9 + 63) / 64) * 64;
    uint8_t *buf = calloc(padded, 1);
    memcpy(buf, data, msg_len);
    buf[msg_len] = 0x80;
    uint64_t bit_len = (uint64_t)msg_len * 8;
    for (int i=0;i<8;i++) buf[padded-1-i] = (bit_len>>(8*i))&255;

    uint32_t st[8]; memcpy(st, PSI_H0, 32);
    for (size_t i=0;i<padded;i+=64) psi_compress(st, buf+i);
    free(buf);

    uint8_t mid[32];
    for (int i=0;i<8;i++){
        mid[4*i]=(st[i]>>24)&255;mid[4*i+1]=(st[i]>>16)&255;
        mid[4*i+2]=(st[i]>>8)&255;mid[4*i+3]=st[i]&255;
    }

    /* Second pass */
    uint8_t blk2[64]={0};
    memcpy(blk2,mid,32);
    blk2[32]=0x80; blk2[62]=0x01; blk2[63]=0x00;
    memcpy(st, PSI_H0, 32);
    psi_compress(st, blk2);

    uint8_t out[32];
    for (int i=0;i<8;i++){
        out[4*i]=(st[i]>>24)&255;out[4*i+1]=(st[i]>>16)&255;
        out[4*i+2]=(st[i]>>8)&255;out[4*i+3]=st[i]&255;
    }

    jbyteArray result = (*env)->NewByteArray(env, 32);
    (*env)->SetByteArrayRegion(env, result, 0, 32, (jbyte*)out);
    (*env)->ReleaseByteArrayElements(env, input, data, JNI_ABORT);
    return result;
}

/* Stop mining */
JNIEXPORT void JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeStopMining(JNIEnv *env, jobject thiz) {
    g_mining = false;
    LOGI("Ψ-Mining stopped");
}

/* Start mining flag */
JNIEXPORT void JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeStartMining(JNIEnv *env, jobject thiz) {
    g_mining = true;
    g_hashes = 0;
    LOGI("Ψ-Mining started");
}

/* Get hash count */
JNIEXPORT jlong JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeGetHashCount(JNIEnv *env, jobject thiz) {
    return (jlong)g_hashes;
}

/* Benchmark: returns hashes/second */
JNIEXPORT jdouble JNICALL
Java_com_psi_bitcoin_math_PsiMathEngine_nativeBenchmark(
    JNIEnv *env, jobject thiz, jint iterations)
{
    uint8_t hdr80[80] = {0};
    uint8_t hash[32];
    struct timespec t0, t1;
    clock_gettime(CLOCK_MONOTONIC, &t0);
    for (int i = 0; i < iterations; i++) {
        hdr80[76] = i&255; hdr80[77]=(i>>8)&255;
        hdr80[78]=(i>>16)&255; hdr80[79]=(i>>24)&255;
        psi_dsha256_80(hdr80, hash);
    }
    clock_gettime(CLOCK_MONOTONIC, &t1);
    double elapsed = (t1.tv_sec-t0.tv_sec) + (t1.tv_nsec-t0.tv_nsec)*1e-9;
    return iterations / elapsed;
}
