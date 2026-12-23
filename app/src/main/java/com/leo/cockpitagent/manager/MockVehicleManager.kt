package com.leo.cockpitagent.manager

import com.leo.cockpitagent.model.WeatherInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 模拟车控状态,替代真实 VHAL/CarPropertyManager 的可观察属性。 */
data class MockClimateState(
    /** 空调目标温度,单位摄氏度。 */
    val targetTemperature: Int = 16,
    /** 座椅加热是否开启。 */
    val seatHeating: Boolean = false,
)

/** 模拟车辆管理器:把界面动作真正落到“车上”的状态,方便演示与后续替换真实信号。 */
object MockVehicleManager {

    /** 内部可变车控状态。 */
    private val _climate = MutableStateFlow(MockClimateState())

    /** 暴露给 UI 只读观察的空调状态。 */
    val climate: StateFlow<MockClimateState> = _climate.asStateFlow()

    /** 设置空调目标温度,越界时夹到 16-30°C。 */
    fun setClimateTemperature(temperature: Int) {
        _climate.update { it.copy(targetTemperature = temperature.coerceIn(16, 30)) }
    }

    /** 打开或关闭座椅加热。 */
    fun setHeating(heating: Boolean) {
        _climate.update { it.copy(seatHeating = heating) }
    }

    /** 获取当前车控状态快照,供提示词与界面读取。 */
    fun getClimateState(): MockClimateState = _climate.value

    /**
     * 获取当前天气
     */
    fun getWeatherInfo() = WeatherInfo()

    /**
     * 获取空调温度
     */
    fun getClimateTemperature(): Int = _climate.value.targetTemperature

    /**
     * 获取座椅加热状态
     */
    fun getHeatingState(): Boolean = _climate.value.seatHeating
}
