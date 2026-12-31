#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static int append(char **out,size_t *len,const char *s,size_t n) {
    char *next = realloc(*out,*len+n+1);
    if (!next) return 0;
    *out=next; memcpy(next+*len,s,n); *len+=n; next[*len]=0; return 1;
}
static int drain(tinyasr_file *file,char **out,size_t *len) {
    const char *piece;
    while ((piece=tinyasr_file_next(file))!=NULL) {
        if (*len>1 && !append(out,len,",",1)) return 0;
        if (!append(out,len,piece,strlen(piece))) return 0;
    }
    return 1;
}
JNIEXPORT jbyteArray JNICALL Java_com_localdictation_app_NativeTinyAsr_transcribe(
    JNIEnv *env,jobject self,jlong model_handle,jstring lang,jfloatArray audio) {
    (void)self;
    const char *lp=NULL;
    char error[512]={0}; char *out=NULL; size_t len=0;
    tinyasr_models *m=(tinyasr_models *)(intptr_t)model_handle; tinyasr_file *f=NULL;
    jbyteArray result=NULL;
    lp=(*env)->GetStringUTFChars(env,lang,NULL);
    if (!m||!lp) goto cleanup;
    f=tinyasr_file_new(m,lp,4,error,sizeof error);
    if (!f) goto cleanup;
    if (!append(&out,&len,"[",1)) goto cleanup;
    jfloat chunk[16000]; jsize total=(*env)->GetArrayLength(env,audio);
    for (jsize i=0;i<total;) {
        jsize n=total-i>16000?16000:total-i;
        (*env)->GetFloatArrayRegion(env,audio,i,n,chunk);
        if ((*env)->ExceptionCheck(env)) goto cleanup;
        tinyasr_file_push(f,chunk,(size_t)n);
        if (!drain(f,&out,&len)) goto cleanup;
        i+=n;
    }
    tinyasr_file_finish(f);
    if (!drain(f,&out,&len)||!append(&out,&len,"]",1)) goto cleanup;
    result=(*env)->NewByteArray(env,(jsize)len);
    if (result) (*env)->SetByteArrayRegion(env,result,0,(jsize)len,(const jbyte *)out);
cleanup:
    free(out); if(f)tinyasr_file_free(f);
    if(lp)(*env)->ReleaseStringUTFChars(env,lang,lp);
    if (!result && !(*env)->ExceptionCheck(env)) {
        jclass klass=(*env)->FindClass(env,"java/lang/IllegalStateException");
        if(klass)(*env)->ThrowNew(env,klass,error[0]?error:"TinyASR no pudo completar la inferencia");
    }
    return result;
}


/* Live sessions are confined to one Kotlin inference worker. The capture thread
 * only queues PCM and never touches these pointers. */
typedef struct {
    tinyasr_session *session;
} live_session;

static void live_free(live_session *s) {
    if (!s) return;
    if (s->session) tinyasr_session_free(s->session);
    free(s);
}
static void live_error(JNIEnv *env, const char *message) {
    if (!(*env)->ExceptionCheck(env)) {
        jclass k = (*env)->FindClass(env,"java/lang/IllegalStateException");
        if (k) (*env)->ThrowNew(env,k,message);
    }
}
static jbyteArray live_json(JNIEnv *env,const char *json) {
    if (!json) { live_error(env,"TinyASR no devolvió eventos"); return NULL; }
    size_t len=strlen(json);
    if (len>INT32_MAX) { live_error(env,"Respuesta TinyASR demasiado grande"); return NULL; }
    jbyteArray result=(*env)->NewByteArray(env,(jsize)len);
    if(result) (*env)->SetByteArrayRegion(env,result,0,(jsize)len,(const jbyte *)json);
    return result;
}

/* A process cache owns this model pointer. An exclusive Kotlin lease ensures
 * no session or batch call can overlap a free or another decode. */
JNIEXPORT jlong JNICALL Java_com_localdictation_app_NativeTinyAsr_loadModels(
    JNIEnv *env,jobject self,jstring model,jstring vad) {
    (void)self;
    const char *mp=NULL,*vp=NULL;
    char error[512]={0};
    tinyasr_models *m=NULL;
    mp=(*env)->GetStringUTFChars(env,model,NULL);
    if(mp) vp=(*env)->GetStringUTFChars(env,vad,NULL);
    if(mp&&vp) {
        m=tinyasr_load_file(mp,vp,error,sizeof error);
        if(m) tinyasr_set_threads(m,2);
    }
    if(mp)(*env)->ReleaseStringUTFChars(env,model,mp);
    if(vp)(*env)->ReleaseStringUTFChars(env,vad,vp);
    if(!m) { live_error(env,error[0]?error:"No se pudo cargar TinyASR"); return 0; }
    return (jlong)(intptr_t)m;
}
JNIEXPORT void JNICALL Java_com_localdictation_app_NativeTinyAsr_freeModels(
    JNIEnv *env,jobject self,jlong handle) {
    (void)env; (void)self;
    tinyasr_models *m=(tinyasr_models *)(intptr_t)handle;
    if(m) tinyasr_free(m);
}
JNIEXPORT jlong JNICALL Java_com_localdictation_app_NativeTinyAsr_streamOpen(
    JNIEnv *env,jobject self,jlong model_handle,jstring lang) {
    (void)self;
    const char *lp=NULL;
    char error[512]={0};
    tinyasr_models *m=(tinyasr_models *)(intptr_t)model_handle;
    live_session *s=calloc(1,sizeof(*s));
    if(!s) { live_error(env,"Memoria insuficiente"); return 0; }
    lp=(*env)->GetStringUTFChars(env,lang,NULL);
    if(m&&lp) s->session=tinyasr_session_new(m,lp,NULL,4,0,error,sizeof error);
    if(lp)(*env)->ReleaseStringUTFChars(env,lang,lp);
    if(!s->session) {
        live_free(s);
        live_error(env,error[0]?error:"No se pudo iniciar TinyASR en vivo");
        return 0;
    }
    return (jlong)(intptr_t)s;
}
JNIEXPORT jbyteArray JNICALL Java_com_localdictation_app_NativeTinyAsr_streamPush(
    JNIEnv *env,jobject self,jlong handle,jfloatArray samples) {
    (void)self;
    live_session *s=(live_session *)(intptr_t)handle;
    if(!s||!s->session) { live_error(env,"Sesión no disponible"); return NULL; }
    jsize n=(*env)->GetArrayLength(env,samples);
    if(n<1||n>16000) { live_error(env,"Bloque de audio inválido"); return NULL; }
    jfloat chunk[16000];
    (*env)->GetFloatArrayRegion(env,samples,0,n,chunk);
    if((*env)->ExceptionCheck(env)) return NULL;
    return live_json(env,tinyasr_session_push(s->session,chunk,(size_t)n));
}
JNIEXPORT jbyteArray JNICALL Java_com_localdictation_app_NativeTinyAsr_streamFinish(
    JNIEnv *env,jobject self,jlong handle) {
    (void)self;
    live_session *s=(live_session *)(intptr_t)handle;
    if(!s||!s->session) { live_error(env,"Sesión no disponible"); return NULL; }
    return live_json(env,tinyasr_session_finish(s->session));
}
JNIEXPORT void JNICALL Java_com_localdictation_app_NativeTinyAsr_streamClose(
    JNIEnv *env,jobject self,jlong handle) {
    (void)env; (void)self;
    live_free((live_session *)(intptr_t)handle);
}
