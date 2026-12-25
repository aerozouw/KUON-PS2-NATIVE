namespace ps2host { int Main(int, char**); } extern "C" __attribute__((visibility("default"))) int SDL_main(int c, char** v) { return ps2host::Main(c, v); }
