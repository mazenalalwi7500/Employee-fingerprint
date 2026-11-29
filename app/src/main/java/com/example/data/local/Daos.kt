package com.example.data.local

import androidx.room.*
import com.example.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface OrganizationDao {
    @Query("SELECT * FROM organizations ORDER BY id DESC")
    fun getAllOrganizations(): Flow<List<OrganizationEntity>>

    @Query("SELECT * FROM organizations WHERE joinCode = :code LIMIT 1")
    suspend fun getOrganizationByCode(code: String): OrganizationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrganization(org: OrganizationEntity): Long

    @Update
    suspend fun updateOrganization(org: OrganizationEntity)

    @Delete
    suspend fun deleteOrganization(org: OrganizationEntity)
}

@Dao
interface BranchDao {
    @Query("SELECT * FROM branches WHERE orgId = :orgId")
    fun getBranchesForOrg(orgId: Long): Flow<List<BranchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBranch(branch: BranchEntity): Long
}

@Dao
interface EmployeeDao {
    @Query("SELECT * FROM employees ORDER BY id DESC")
    fun getAllEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE orgId = :orgId")
    fun getEmployeesForOrg(orgId: Long): Flow<List<EmployeeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployee(employee: EmployeeEntity): Long

    @Update
    suspend fun updateEmployee(employee: EmployeeEntity)

    @Delete
    suspend fun deleteEmployee(employee: EmployeeEntity)
}

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM attendance_records ORDER BY id DESC")
    fun getAllAttendanceRecords(): Flow<List<AttendanceRecordEntity>>

    @Query("SELECT * FROM attendance_records WHERE employeeId = :empId ORDER BY id DESC")
    fun getRecordsForEmployee(empId: Long): Flow<List<AttendanceRecordEntity>>

    @Query("SELECT * FROM attendance_records WHERE orgName = :orgName ORDER BY id DESC")
    fun getRecordsForOrg(orgName: String): Flow<List<AttendanceRecordEntity>>

    @Query("SELECT * FROM attendance_records WHERE employeeCode = :empCode AND date = :date ORDER BY id DESC LIMIT 1")
    suspend fun getTodayRecord(empCode: String, date: String): AttendanceRecordEntity?

    @Query("UPDATE attendance_records SET checkOutTime = :checkOutTime, status = :status WHERE id = :id")
    suspend fun updateCheckOutTime(id: Long, checkOutTime: String, status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendanceRecord(record: AttendanceRecordEntity): Long
}

@Dao
interface PaymentGatewayDao {
    @Query("SELECT * FROM payment_gateways")
    fun getAllGateways(): Flow<List<PaymentGatewayEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGateway(gateway: PaymentGatewayEntity)

    @Update
    suspend fun updateGateway(gateway: PaymentGatewayEntity)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY id DESC")
    fun getAllTransactions(): Flow<List<TransactionRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionRecordEntity)
}
