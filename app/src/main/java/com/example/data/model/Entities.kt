package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "organizations")
data class OrganizationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val orgType: String,
    val adminEmail: String,
    val joinCode: String,
    val logoResName: String = "",
    val status: String = "نشط",
    val mrrAmountYer: Long = 0,
    val totalEmployees: Int = 0,
    val activeBranches: Int = 0,
    val createdAt: String = ""
)

@Entity(tableName = "branches")
data class BranchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orgId: Long,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 0,
    val isActive: Boolean = true
)

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orgId: Long,
    val branchId: Long,
    val employeeCode: String,
    val fullName: String,
    val email: String,
    val role: String = "موظف",
    val status: String = "معتمد",
    val registeredDevice: String = "",
    val avatarInitial: String = ""
)

@Entity(tableName = "attendance_records")
data class AttendanceRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val employeeId: Long,
    val employeeName: String,
    val employeeCode: String,
    val orgName: String,
    val branchName: String,
    val checkInTime: String,
    val checkOutTime: String = "--:--",
    val date: String,
    val status: String,
    val geofenceStatus: String,
    val verificationMethod: String = "بصمة حيوية + GPS",
    val distanceMeters: Int = 0,
    val deviceModel: String = ""
)

@Entity(tableName = "payment_gateways")
data class PaymentGatewayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gatewayName: String,
    val providerCode: String,
    val description: String,
    val isEnabled: Boolean = true,
    val totalVolumeYer: Long = 0,
    val transactionCount: Int = 0,
    val iconName: String = "account_balance_wallet"
)

@Entity(tableName = "transactions")
data class TransactionRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orgName: String,
    val amountYer: Long,
    val paymentMethod: String,
    val timestamp: String,
    val status: String = "مكتمل"
)
