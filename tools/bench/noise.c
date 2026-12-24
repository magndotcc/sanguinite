// Times 4 ms of fixed work 20 times a second for 30 s, as a server ticks: how much the machine itself adds to the longest ticks.
// gcc -O2 -o noise noise.c && taskset -c 0-3 ./noise, on the machine for measurements and under its lock.
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
static long now(void){struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec*1000000000L+t.tv_nsec;}
static int cmp(const void*a,const void*b){long x=*(long*)a,y=*(long*)b;return x<y?-1:x>y;}
static volatile unsigned long sink;
static void work(long n){unsigned long x=1;for(long i=0;i<n;i++)x=x*6364136223846793005UL+1;sink=x;}
int main(void){long best=1L<<60;for(int i=0;i<50;i++){long t=now();work(1000000);t=now()-t;if(t<best)best=t;}
long n=(long)(4e6/best*1e6);static long d[600];for(int i=0;i<600;i++){long t=now();work(n);d[i]=now()-t;struct timespec s={0,50000000-d[i]>0?50000000-d[i]:0};nanosleep(&s,0);}
qsort(d,600,sizeof*d,cmp);printf("4.00 ms of work: median %.2f p90 %.2f p99 %.2f most %.2f ms\n",d[300]/1e6,d[540]/1e6,d[594]/1e6,d[599]/1e6);}
