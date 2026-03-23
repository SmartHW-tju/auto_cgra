#include <iostream>
#include <fstream>
#include <nlohmann/json.hpp>

int main() {
    // 打开JSON文件
    std::ifstream json_file("/home/mprl/fpga/wzz/auto_cgra/tests/tmp/aff_info.json");  // 替换为你的JSON文件路径

    if (json_file.is_open()) {
        // 读取JSON内容
        nlohmann::json json_data;
        json_file >> json_data;

        // 访问JSON数据

        for (auto& entry : json_data.items()) {
            std::string key = entry.key();
            int int_key = std::stoi(key);
            std::cout << "Key: " << int_key << std::endl;
            for (const auto& element : entry.value()) {
                std::cout << element << std::endl;
            }
        }
    } else {
        std::cerr << "无法打开JSON文件" << std::endl;
    }

    return 0;
}
