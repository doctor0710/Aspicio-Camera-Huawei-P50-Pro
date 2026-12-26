// See FaceNet.hpp.

#include "FaceNet.hpp"

#include <opencv2/imgproc.hpp>
#include <opencv2/objdetect/face.hpp>

#include <algorithm>
#include <cmath>
#include <mutex>

namespace face {
namespace {

constexpr float kOverlap = 0.3f;  // of two boxes that are one face
constexpr int kMostBoxes = 200;

std::mutex gMutex;
cv::Ptr<cv::FaceDetectorYN> gDetector;

}  // namespace

bool loadModel(const char* data, size_t size) {
    if (!data || size == 0) return false;
    try {
        const std::vector<uchar> model(data, data + size);
        auto detector = cv::FaceDetectorYN::create("onnx", model, {}, cv::Size(320, 320), 0.7f, kOverlap, kMostBoxes);
        if (!detector) return false;
        std::lock_guard<std::mutex> lock(gMutex);
        gDetector = detector;
        return true;
    } catch (const cv::Exception&) {
        return false;
    }
}

std::vector<Face> detect(const cv::Mat& rgba, int maxSide, float minScore) {
    CV_Assert(rgba.type() == CV_8UC4 && !rgba.empty());
    const float scale = std::min(1.f, static_cast<float>(maxSide) / static_cast<float>(std::max(rgba.cols, rgba.rows)));
    const cv::Size size(static_cast<int>(std::lround(rgba.cols * scale)), static_cast<int>(std::lround(rgba.rows * scale)));
    if (size.width < 16 || size.height < 16) return {};
    cv::Mat small, bgr, rows;
    if (size == rgba.size()) small = rgba; else cv::resize(rgba, small, size, 0, 0, cv::INTER_AREA);
    cv::cvtColor(small, bgr, cv::COLOR_RGBA2BGR);
    {
        std::lock_guard<std::mutex> lock(gMutex);
        if (!gDetector) return {};
        gDetector->setInputSize(size);
        gDetector->setScoreThreshold(minScore);
        gDetector->detect(bgr, rows);
        rows = rows.clone();
    }
    std::vector<Face> faces;
    const float sx = static_cast<float>(rgba.cols) / size.width, sy = static_cast<float>(rgba.rows) / size.height;
    for (int r = 0; r < rows.rows; ++r) {
        const auto* v = rows.ptr<float>(r);  // box x y w h, right eye, left eye, nose, mouth corners, score
        faces.push_back({{v[0] * sx, v[1] * sy, v[2] * sx, v[3] * sy}, {(v[4] + v[6]) / 2 * sx, (v[5] + v[7]) / 2 * sy}, v[14]});
    }
    return faces;
}

}  // namespace face
