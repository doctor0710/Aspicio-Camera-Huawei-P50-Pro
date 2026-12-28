// Face detection: YuNet from the OpenCV Zoo (app/src/main/assets/models/face_detection_yunet_2023mar.onnx, MIT),
// run with OpenCV's DNN module.
//
// No JNI/Android headers, like PortraitSegNet.cpp. All functions are thread-safe.
#pragma once

#include <opencv2/core.hpp>

#include <cstddef>
#include <vector>

namespace face {

struct Face {
    cv::Rect2f box;       // forehead to chin, in pixels of the image passed to detect
    cv::Point2f eyes;     // the middle between them
    float score;          // 0..1
};

// Loads the ONNX model from memory (copied). False when it cannot be parsed.
bool loadModel(const char* data, size_t size);

// Faces in an upright RGBA image with at least [minScore], searched at [maxSide] pixels at most.
std::vector<Face> detect(const cv::Mat& rgba, int maxSide, float minScore);

}  // namespace face
