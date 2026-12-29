// awake N: N threads that spin at the lowest priority there is, so that the processor's clock stays up while a server is measured
#define _GNU_SOURCE
#include <sched.h>
#include <pthread.h>
#include <stdlib.h>
#include <unistd.h>
static void*spin(void*p){struct sched_param s={0};sched_setscheduler(0,SCHED_IDLE,&s);for(;;)__builtin_ia32_pause();return p;}
int main(int c,char**v){int n=c>1?atoi(v[1]):1;pthread_t t;for(int i=1;i<n;i++)pthread_create(&t,0,spin,0);spin(0);}
