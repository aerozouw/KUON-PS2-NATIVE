#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
int main(int c, char** v) {
    void* h = dlopen(v[1], RTLD_NOW | RTLD_GLOBAL); if (!h) { puts(dlerror()); return 1; }
    int (*m)(int, char**) = dlsym(h, "SDL_main"); if (!m) m = dlsym(h, "main"); if (!m) { puts("no main"); return 2; }
    int r = m(c - 1, v + 1); fflush(0); _Exit(r);
}
