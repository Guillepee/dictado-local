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
    JNIEnv *env,jobject self,jstring model,jstring vad,jstring lang,jfloatArray audio) {
    (void)self;
    const char *mp=NULL,*vp=NULL,*lp=NULL;
    char error[512]={0}; char *out=NULL; size_t len=0;
    tinyasr_models *m=NULL; tinyasr_file *f=NULL;
    jbyteArray result=NULL;
    mp=(*env)->GetStringUTFChars(env,model,NULL);
    vp=(*env)->GetStringUTFChars(env,vad,NULL);
    lp=(*env)->GetStringUTFChars(env,lang,NULL);
    if (!mp||!vp||!lp) goto cleanup;
    m=tinyasr_load_file(mp,vp,error,sizeof error);
    if (!m) goto cleanup;
    tinyasr_set_threads(m,2);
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
    free(out); if(f)tinyasr_file_free(f); if(m)tinyasr_free(m);
    if(mp)(*env)->ReleaseStringUTFChars(env,model,mp);
    if(vp)(*env)->ReleaseStringUTFChars(env,vad,vp);
    if(lp)(*env)->ReleaseStringUTFChars(env,lang,lp);
    if (!result && !(*env)->ExceptionCheck(env)) {
        jclass klass=(*env)->FindClass(env,"java/lang/IllegalStateException");
        if(klass)(*env)->ThrowNew(env,klass,error[0]?error:"TinyASR no pudo completar la inferencia");
    }
    return result;
}
