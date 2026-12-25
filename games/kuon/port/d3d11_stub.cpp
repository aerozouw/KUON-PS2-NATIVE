// EXPERIMENTAL: the engine's D3D11 display refers to this even when its D3D11
// renderer is left out (PS2GPU_D3D11 off). No such image exists then: its
// callers take nullptr as "nothing to show". Vulkan's display does not use it.
#include <cstdint>
struct ID3D11ShaderResourceView;
namespace ps2gpu {
namespace vk11 {
ID3D11ShaderResourceView* ImageSrv(std::uint64_t, std::uint32_t*, std::uint32_t*) { return nullptr; }
}  // namespace vk11
}  // namespace ps2gpu
