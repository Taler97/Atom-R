package org.atom.demo.tool;

import java.util.Map;

/**
 * 模拟天气服务工具——验证工具调用在治理上下文中执行。
 */
public class WeatherService {

    private static final Map<String, String> WEATHER = Map.of(
            "Beijing", "25°C, Sunny",
            "Shanghai", "28°C, Cloudy",
            "Shenzhen", "32°C, Rainy",
            "New York", "20°C, Clear",
            "London", "15°C, Drizzle"
    );

    public String getWeather(String city) {
        simulateLatency();
        String weather = WEATHER.get(city);
        return weather != null ? city + ": " + weather : city + ": Unknown location";
    }

    private void simulateLatency() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
