#pragma once

#include <cstddef>
#include <vector>

namespace automix {

inline constexpr double kBeatSpectrogramSampleRate = 22050;
inline constexpr size_t kBeatSpectrogramMels = 128;
inline constexpr size_t kBeatSpectrogramFft = 1024;

inline constexpr size_t kBeatSpectrogramHop = 441;

struct BeatSpectrogram {

  std::vector<float> values;
  size_t frames = 0;
};

BeatSpectrogram ComputeBeatSpectrogram(
  const std::vector<float>& samples,
  double sample_rate
);

}
