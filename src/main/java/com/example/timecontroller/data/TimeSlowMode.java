package com.example.timecontroller.data;

/**
 * 时缓作用范围模式
 */
public enum TimeSlowMode {
    /** 全局: 整个维度所有非玩家实体受影响 */
    GLOBAL,
    /** 球形跟随: 以施法者为中心,半径内的实体受影响 */
    SPHERE_FOLLOW,
    /** 球形固定: 以施放时的坐标为中心,半径内的实体受影响 */
    SPHERE_FIXED,
    /** 目标列表: 仅指定 UUID 的实体受影响 */
    TARGETS
}
