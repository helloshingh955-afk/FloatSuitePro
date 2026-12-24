#include <jni.h>
#include <string>
#include <vector>
#include <sstream>
#include <cmath>
#include <cctype>
#include <iomanip>
#include <algorithm>

static std::string formatNumber(double val) {
    if (std::isnan(val) || std::isinf(val)) return "";
    bool neg = val < 0;
    if (neg) val = -val;

    double rounded = std::round(val * 100.0) / 100.0;
    long long intPart = static_cast<long long>(rounded);
    double fracPart = rounded - static_cast<double>(intPart);

    std::string intStr = std::to_string(intPart);
    std::string withCommas;
    int count = 0;
    for (int i = static_cast<int>(intStr.size()) - 1; i >= 0; --i) {
        if (count > 0 && count % 3 == 0) withCommas.push_back(',');
        withCommas.push_back(intStr[i]);
        count++;
    }
    std::reverse(withCommas.begin(), withCommas.end());

    std::string result = neg ? "-" + withCommas : withCommas;
    if (fracPart > 0.0001) {
        std::ostringstream oss;
        oss << std::fixed << std::setprecision(2) << fracPart;
        std::string f = oss.str();
        if (f.size() >= 2 && f[0] == '0') {
            std::string dec = f.substr(1);
            while (dec.size() > 1 && dec.back() == '0') dec.pop_back();
            if (dec != ".") result += dec;
        }
    }
    return result;
}

class ExprParser {
    const std::string &s;
    size_t pos = 0;
public:
    bool valid = true;
    explicit ExprParser(const std::string &str) : s(str) {}

    void skipSpaces() {
        while (pos < s.size() && std::isspace(static_cast<unsigned char>(s[pos]))) pos++;
    }

    bool canStartFactor() {
        skipSpaces();
        if (pos >= s.size()) return false;
        char c = s[pos];
        return std::isdigit(static_cast<unsigned char>(c)) || c == '.' || c == '(';
    }

    double parseExpression() {
        double left = parseTerm();
        while (true) {
            skipSpaces();
            if (pos >= s.size()) break;
            char op = s[pos];
            if (op == '+' || op == '-') {
                pos++;
                size_t beforeTerm = pos;
                double right = parseTerm();
                // Check if term ended with standalone '%' (like 100 + 20%)
                // Handled inside parseTerm if followed by a number (like 20%50 = 10)
                (void)beforeTerm;
                left = (op == '+') ? (left + right) : (left - right);
            } else {
                break;
            }
        }
        return left;
    }

    double parseTerm() {
        double left = parseFactor();
        while (true) {
            skipSpaces();
            if (pos >= s.size()) break;
            char op = s[pos];
            if (op == '*' || op == '/') {
                pos++;
                double right = parseFactor();
                skipSpaces();
                if (pos < s.size() && s[pos] == '%') {
                    pos++;
                    right = right / 100.0;
                }
                if (op == '/') {
                    if (std::fabs(right) < 1e-12) { valid = false; return 0.0; }
                    left /= right;
                } else {
                    left *= right;
                }
            } else if (op == '%') {
                pos++;
                if (canStartFactor()) {
                    // e.g. 23%100 -> (23 / 100) * 100 = 23
                    double right = parseFactor();
                    left = (left / 100.0) * right;
                } else {
                    left = left / 100.0;
                }
            } else if (op == '(') {
                // Implicit multiplication e.g. 2(3+4)
                double right = parseFactor();
                left *= right;
            } else {
                break;
            }
        }
        return left;
    }

    double parseFactor() {
        skipSpaces();
        if (pos >= s.size()) { valid = false; return 0.0; }
        if (s[pos] == '+') { pos++; return parseFactor(); }
        if (s[pos] == '-') { pos++; return -parseFactor(); }
        if (s[pos] == '(') {
            pos++;
            double val = parseExpression();
            skipSpaces();
            if (pos < s.size() && s[pos] == ')') pos++;
            return val;
        }
        size_t start = pos;
        bool hasDigit = false;
        while (pos < s.size() && (std::isdigit(static_cast<unsigned char>(s[pos])) || s[pos] == '.' || s[pos] == ',')) {
            if (std::isdigit(static_cast<unsigned char>(s[pos]))) hasDigit = true;
            pos++;
        }
        if (!hasDigit) { valid = false; return 0.0; }
        std::string numStr;
        for (size_t i = start; i < pos; ++i) {
            if (s[i] != ',') numStr.push_back(s[i]);
        }
        try {
            return std::stod(numStr);
        } catch (...) {
            valid = false;
            return 0.0;
        }
    }
};

static std::string toLowerStr(std::string s) {
    for (char &c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

static bool evalSingleLine(const std::string &fullLine, const std::vector<double> &prevVals, double &outVal) {
    // Strip @comment / @name from the line before evaluating math
    size_t atPos = fullLine.find('@');
    std::string rawLine = (atPos != std::string::npos) ? fullLine.substr(0, atPos) : fullLine;
    std::string lower = toLowerStr(rawLine);

    size_t hashPos = lower.find('#');
    if (hashPos != std::string::npos) {
        // 1. Range syntax: #12to30 add / sum / avg / mul
        size_t toPos = lower.find("to", hashPos);
        if (toPos != std::string::npos) {
            int startLine = 0, endLine = 0;
            size_t i = hashPos + 1;
            while (i < toPos && std::isdigit(static_cast<unsigned char>(lower[i]))) {
                startLine = startLine * 10 + (lower[i] - '0');
                i++;
            }
            size_t j = toPos + 2;
            while (j < lower.size() && !std::isdigit(static_cast<unsigned char>(lower[j]))) j++;
            while (j < lower.size() && std::isdigit(static_cast<unsigned char>(lower[j]))) {
                endLine = endLine * 10 + (lower[j] - '0');
                j++;
            }
            if (startLine >= 1 && endLine >= startLine) {
                bool isAvg = lower.find("avg", j) != std::string::npos;
                bool isMul = lower.find("mul", j) != std::string::npos;
                double acc = isMul ? 1.0 : 0.0;
                int cnt = 0;
                for (int r = startLine; r <= endLine; ++r) {
                    if (r - 1 >= 0 && r - 1 < static_cast<int>(prevVals.size())) {
                        double v = prevVals[r - 1];
                        if (!std::isnan(v)) {
                            if (isMul) acc *= v; else acc += v;
                            cnt++;
                        }
                    }
                }
                if (cnt == 0) return false;
                outVal = isAvg ? (acc / cnt) : acc;
                return true;
            }
        }

        // 2. Row reference formulas: #1+2+3, #1*2*3, #1x2, #1d2, #1,2,3, #1st+3rd
        std::string expanded;
        size_t p = hashPos + 1;
        while (p < lower.size()) {
            char c = lower[p];
            if (c == '#') {
                p++;
            } else if (std::isdigit(static_cast<unsigned char>(c))) {
                int lineNum = 0;
                while (p < lower.size() && std::isdigit(static_cast<unsigned char>(lower[p]))) {
                    lineNum = lineNum * 10 + (lower[p] - '0');
                    p++;
                }
                if (p + 1 < lower.size()) {
                    std::string suf = lower.substr(p, 2);
                    if (suf == "st" || suf == "nd" || suf == "rd" || suf == "th") p += 2;
                }
                if (lineNum >= 1 && lineNum - 1 < static_cast<int>(prevVals.size()) && !std::isnan(prevVals[lineNum - 1])) {
                    std::ostringstream oss;
                    oss << std::fixed << std::setprecision(6) << prevVals[lineNum - 1];
                    expanded += oss.str();
                } else {
                    expanded += "0";
                }
            } else if (c == ',') {
                expanded.push_back('+');
                p++;
            } else if (c == 'x') {
                expanded.push_back('*');
                p++;
            } else if (c == 'd') {
                expanded.push_back('/');
                p++;
            } else if (c == '[' || c == '{') {
                expanded.push_back('(');
                p++;
            } else if (c == ']' || c == '}') {
                expanded.push_back(')');
                p++;
            } else if (c == '+' || c == '-' || c == '*' || c == '/' || c == '%' || c == '(' || c == ')' || c == ' ') {
                expanded.push_back(c);
                p++;
            } else {
                p++;
            }
        }
        ExprParser parser(expanded);
        double res = parser.parseExpression();
        if (parser.valid) {
            outVal = res;
            return true;
        }
        return false;
    }

    // 3. Normal BODMAS expression with [], {}, (), d/D for divide, x/X for multiply, % support
    std::string mathOnly;
    bool foundDigit = false;
    for (size_t i = 0; i < rawLine.size(); ++i) {
        char c = rawLine[i];
        bool prevAlpha = (i > 0 && std::isalpha(static_cast<unsigned char>(rawLine[i - 1])));
        bool nextAlpha = (i + 1 < rawLine.size() && std::isalpha(static_cast<unsigned char>(rawLine[i + 1])));

        if (c == '[' || c == '{') {
            mathOnly.push_back('(');
        } else if (c == ']' || c == '}') {
            mathOnly.push_back(')');
        } else if ((c == 'd' || c == 'D') && !prevAlpha && !nextAlpha) {
            mathOnly.push_back('/');
        } else if ((c == 'x' || c == 'X') && !prevAlpha && !nextAlpha) {
            mathOnly.push_back('*');
        } else if (std::isdigit(static_cast<unsigned char>(c)) || c == '.' || c == ',' ||
                   c == '+' || c == '-' || c == '*' || c == '/' || c == '%' || c == '(' || c == ')') {
            if (std::isdigit(static_cast<unsigned char>(c))) foundDigit = true;
            mathOnly.push_back(c);
        } else if (c == ' ') {
            mathOnly.push_back(' ');
        }
    }
    if (!foundDigit) return false;

    ExprParser parser(mathOnly);
    double res = parser.parseExpression();
    if (parser.valid) {
        outVal = res;
        return true;
    }
    return false;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_abhishek_floatsuite_NativeEngine_evaluateWorksheet(
        JNIEnv *env, jobject /* this */, jstring inputText) {
    const char *raw = env->GetStringUTFChars(inputText, nullptr);
    std::string text(raw ? raw : "");
    env->ReleaseStringUTFChars(inputText, raw);

    std::vector<double> vals;
    std::ostringstream out;
    std::istringstream iss(text);
    std::string line;
    bool first = true;

    while (std::getline(iss, line)) {
        if (!first) out << "\n";
        first = false;
        double val = NAN;
        if (evalSingleLine(line, vals, val)) {
            vals.push_back(val);
            out << formatNumber(val);
        } else {
            vals.push_back(NAN);
            out << "";
        }
    }
    return env->NewStringUTF(out.str().c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_abhishek_floatsuite_NativeEngine_hitTestStroke(
        JNIEnv *env, jobject /* this */, jfloatArray points, jfloat tx, jfloat ty, jfloat radius) {
    jsize len = env->GetArrayLength(points);
    if (len < 2) return JNI_FALSE;
    jfloat *pts = env->GetFloatArrayElements(points, nullptr);
    float r2 = radius * radius;
    bool hit = false;
    for (jsize i = 0; i + 1 < len; i += 2) {
        float dx = pts[i] - tx;
        float dy = pts[i + 1] - ty;
        if (dx * dx + dy * dy <= r2) {
            hit = true;
            break;
        }
    }
    env->ReleaseFloatArrayElements(points, pts, JNI_ABORT);
    return hit ? JNI_TRUE : JNI_FALSE;
}
