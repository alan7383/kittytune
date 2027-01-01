// Development builds only: says when the screen stood still and what the main thread was doing. tools/ios/use.sh reads it.
#if DEBUG
#import <Foundation/Foundation.h>
#import <Metal/Metal.h>
#import <objc/runtime.h>
#include <dlfcn.h>
#include <mach/mach.h>
#include <sys/resource.h>
#include <execinfo.h>
#include <pthread.h>
#include <signal.h>
#include <stdatomic.h>
#include <time.h>

enum { FRAMES = 70, LOOKS = 6, HELD_MS = 250 };
static void *frames[FRAMES];
static int depth;
static atomic_bool looked, answered;
static pthread_t screen;

static void look(int number) { depth = backtrace(frames, FRAMES); atomic_store(&looked, true); }
static double now(void) { return clock_gettime_nsec_np(CLOCK_UPTIME_RAW) / 1e6; }
static void rest(int ms) { struct timespec t = { 0, ms * 1000000L }; nanosleep(&t, NULL); }

/// The app's own calls, innermost first: the rest is the system's and Compose's.
static NSString *describe(void) {
    NSMutableArray *lines = [NSMutableArray array];
    for (int i = 0; i < depth && lines.count < 28; i++) {
        Dl_info info;
        if (!dladdr(frames[i], &info) || !info.dli_sname) continue;
        NSString *name = [NSString stringWithUTF8String:info.dli_sname];
        [lines addObject:name.length > 130 ? [name substringToIndex:130] : name];
    }
    return [lines componentsJoinedByString:@" < "];
}

static void *watch(void *unused) {
    while (true) @autoreleasepool {
        double asked = now(), next = HELD_MS;
        NSMutableArray *seen = [NSMutableArray array];
        atomic_store(&answered, false);
        dispatch_async(dispatch_get_main_queue(), ^{ atomic_store(&answered, true); });
        while (!atomic_load(&answered)) {
            rest(10);
            if (now() - asked < next || seen.count >= LOOKS) continue;
            next += HELD_MS;
            atomic_store(&looked, false);
            if (pthread_kill(screen, SIGUSR2)) continue;
            for (int i = 0; i < 100 && !atomic_load(&looked); i++) rest(5);
            if (atomic_load(&looked)) [seen addObject:describe()];
        }
        double held = now() - asked;
        if (held >= HELD_MS) {
            NSLog(@"KittyTune main thread held %.0f ms", held);
            for (NSString *stack in seen) NSLog(@"KittyTune held by %@", stack);
        }
        rest(50);
    }
    return NULL;
}

static atomic_int drawn;
static IMP commit;
static void counted(id buffer, SEL name) { atomic_fetch_add(&drawn, 1); ((void (*)(id, SEL))commit)(buffer, name); }

/// What the app costs: processor time of all its threads, memory as the system counts it against the app, pieces of work given to the graphics
/// processor, one or two for each picture of the screen.
static void *meter(void *unused) {
    double before = 0, at = now();
    while (true) @autoreleasepool {
        for (int i = 0; i < 20; i++) rest(100);
        struct rusage use; getrusage(RUSAGE_SELF, &use);
        double spent = (use.ru_utime.tv_sec + use.ru_stime.tv_sec) * 1e3 + (use.ru_utime.tv_usec + use.ru_stime.tv_usec) / 1e3, t = now();
        task_vm_info_data_t memory; mach_msg_type_number_t count = TASK_VM_INFO_COUNT;
        task_info(mach_task_self(), TASK_VM_INFO, (task_info_t)&memory, &count);
        NSLog(@"KittyTune costs %.0f %% cpu, %.0f MB, %.0f gpu/s", (spent - before) / (t - at) * 100, memory.phys_footprint / 1048576.0, atomic_exchange(&drawn, 0) / (t - at) * 1000);
        before = spent; at = t;
    }
    return NULL;
}

__attribute__((constructor)) static void start(void) {
    id<MTLCommandBuffer> any = [[MTLCreateSystemDefaultDevice() newCommandQueue] commandBuffer];
    Method work = any ? class_getInstanceMethod(object_getClass(any), @selector(commit)) : NULL;
    if (work) commit = method_setImplementation(work, (IMP)counted);
    pthread_t measuring;
    pthread_create(&measuring, NULL, meter, NULL);
    pthread_detach(measuring);
    screen = pthread_self();
    struct sigaction action = { .sa_handler = look, .sa_flags = SA_RESTART };
    sigaction(SIGUSR2, &action, NULL);
    backtrace(frames, FRAMES);  // its first call loads what it needs, which a signal handler may not
    pthread_t thread;
    pthread_create(&thread, NULL, watch, NULL);
    pthread_detach(thread);
}
#endif
