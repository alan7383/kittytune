// ByeDPI for the iOS app: what app/src/main/cpp/byedpi/native-lib.c is to Android.
#include "Bypass.h"

#include <dispatch/dispatch.h>
#include <signal.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#include "error.h"
#include "params.h"
#include "proxy.h"
#include "main.h"
#include "utils.h"

static dispatch_semaphore_t ended;

int kitty_bypass_open(int argc, char **argv) {
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        default_params = params;
        ended = dispatch_semaphore_create(0);
        signal(SIGPIPE, SIG_IGN);
    });
    if (parse_args(argc, argv) < 0) return -1;
    NOT_EXIT = 1;
    int fd = listen_socket((struct sockaddr_ina *)&params.laddr);
    if (fd < 0) reset_params();
    return fd;
}

int kitty_bypass_run(int fd) {
    int result = event_loop(fd);  // closes fd
    reset_params();
    dispatch_semaphore_signal(ended);
    return result;
}

int kitty_bypass_stop(int fd) {
    // Darwin does not wake poll() when the socket it waits on is shut down: a last connection does.
    struct sockaddr_storage at;
    socklen_t size = sizeof(at);
    int known = getsockname(fd, (struct sockaddr *)&at, &size) == 0;
    while (dispatch_semaphore_wait(ended, DISPATCH_TIME_NOW) == 0) {}
    NOT_EXIT = 0;
    if (known) {
        int knock = socket(at.ss_family, SOCK_STREAM, 0);
        if (knock >= 0) {
            connect(knock, (struct sockaddr *)&at, size);
            close(knock);
        }
    }
    return dispatch_semaphore_wait(ended, dispatch_time(DISPATCH_TIME_NOW, 2 * NSEC_PER_SEC)) == 0 ? 0 : -1;
}
