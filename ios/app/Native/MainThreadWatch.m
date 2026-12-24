// Development builds only: says when the screen stood still and what the main thread was doing. tools/ios/use.sh reads it.
#if DEBUG
#import <Foundation/Foundation.h>
#include <dlfcn.h>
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

__attribute__((constructor)) static void start(void) {
    screen = pthread_self();
    struct sigaction action = { .sa_handler = look, .sa_flags = SA_RESTART };
    sigaction(SIGUSR2, &action, NULL);
    backtrace(frames, FRAMES);  // its first call loads what it needs, which a signal handler may not
    pthread_t thread;
    pthread_create(&thread, NULL, watch, NULL);
    pthread_detach(thread);
}
#endif
