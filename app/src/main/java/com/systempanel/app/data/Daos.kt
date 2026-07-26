package com.systempanel.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** 属性表 DAO */
@Dao
interface AttributeDao {
    @Query("SELECT * FROM attributes ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<AttributeEntity>>

    @Query("SELECT * FROM attributes ORDER BY sortOrder ASC")
    suspend fun getAll(): List<AttributeEntity>

    @Query("SELECT * FROM attributes WHERE target = :target")
    suspend fun getByTarget(target: String): AttributeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AttributeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AttributeEntity>)

    @Update
    suspend fun update(entity: AttributeEntity)

    @Query("SELECT COUNT(*) FROM attributes")
    suspend fun count(): Int
}

/** HP 表 DAO（单行 id=1） */
@Dao
interface HpDao {
    @Query("SELECT * FROM hp WHERE id = 1")
    fun observe(): Flow<HpEntity?>

    @Query("SELECT * FROM hp WHERE id = 1")
    suspend fun get(): HpEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: HpEntity)
}

/** 行动日志 DAO */
@Dao
interface ActionLogDao {
    @Query("SELECT * FROM action_logs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ActionLogEntity>>

    /** 今日日志（界面展示用，按时间倒序） */
    @Query("SELECT * FROM action_logs WHERE createdAt >= :dayStart AND createdAt < :dayEnd ORDER BY createdAt DESC")
    fun observeRange(dayStart: Long, dayEnd: Long): Flow<List<ActionLogEntity>>

    /** 某时间段日志（引擎结算/申诉重算用，按时间正序） */
    @Query("SELECT * FROM action_logs WHERE createdAt >= :start AND createdAt < :end ORDER BY createdAt ASC")
    suspend fun getRange(start: Long, end: Long): List<ActionLogEntity>

    @Query("SELECT * FROM action_logs WHERE id = :id")
    suspend fun getById(id: Long): ActionLogEntity?

    /** 已完成判定的日志数（v0.3 称号【初醒】检查用） */
    @Query("SELECT COUNT(*) FROM action_logs WHERE judgeStatus = 'done'")
    suspend fun countDone(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ActionLogEntity): Long

    @Update
    suspend fun update(entity: ActionLogEntity)

    /** 全部日志的创建时间（v0.3.1：面板"连续记录天数"streak 计算用，只要时间戳） */
    @Query("SELECT createdAt FROM action_logs")
    fun observeAllCreatedAt(): Flow<List<Long>>
}

/** 每日简报 DAO */
@Dao
interface DailyReportDao {
    @Query("SELECT * FROM daily_reports ORDER BY date DESC")
    fun observeAll(): Flow<List<DailyReportEntity>>

    @Query("SELECT * FROM daily_reports WHERE date = :date")
    suspend fun getByDate(date: String): DailyReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DailyReportEntity)
}

/** 变动时间线 DAO（v0.2 §3） */
@Dao
interface DeltaRecordDao {
    /** 某 target 的时间线（倒序，详情页展示） */
    @Query("SELECT * FROM delta_records WHERE target = :target ORDER BY createdAt DESC")
    fun observeByTarget(target: String): Flow<List<DeltaRecordEntity>>

    /** 某 target 的时间线（含 hp）倒序取最近若干条 */
    @Query("SELECT * FROM delta_records WHERE target = :target ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getByTarget(target: String, limit: Int): List<DeltaRecordEntity>

    /** 今日某来源的全部记录（健康/屏幕统计幂等去重用） */
    @Query("SELECT * FROM delta_records WHERE source = :source AND createdAt >= :dayStart AND createdAt < :dayEnd")
    suspend fun getBySourceInRange(source: String, dayStart: Long, dayEnd: Long): List<DeltaRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DeltaRecordEntity): Long

    /** 总经验（v0.3 §1.2）：全部正向 delta 累加（衰减/扣分不扣经验，只增不减），表变动时自动刷新 */
    @Query("SELECT COALESCE(SUM(delta), 0) FROM delta_records WHERE delta > 0 AND target != 'meta.competitiveness'")
    fun observeTotalExp(): Flow<Double>

    /** 某时间点之后的全部记录（称号连续天数检查用） */
    @Query("SELECT * FROM delta_records WHERE createdAt >= :since ORDER BY createdAt ASC")
    suspend fun getSince(since: Long): List<DeltaRecordEntity>
}

/** 想法 DAO（v0.2 §4 念叨模式） */
@Dao
interface ThoughtDao {
    @Query("SELECT * FROM thoughts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ThoughtEntity>>

    /** 某时间段内的想法（周报取近 7 天用，时间正序） */
    @Query("SELECT * FROM thoughts WHERE createdAt >= :start AND createdAt < :end ORDER BY createdAt ASC")
    suspend fun getRange(start: Long, end: Long): List<ThoughtEntity>

    /** 今日想法条数（简报附加段落用） */
    @Query("SELECT COUNT(*) FROM thoughts WHERE createdAt >= :dayStart AND createdAt < :dayEnd")
    suspend fun countInRange(dayStart: Long, dayEnd: Long): Int

    /** 想法总条数（v0.3 称号【收藏家】检查用） */
    @Query("SELECT COUNT(*) FROM thoughts")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ThoughtEntity): Long

    @Update
    suspend fun update(entity: ThoughtEntity)

    /** 删除想法（v0.3.1：想法列表左滑删除，媒体附件由 ViewModel 级联处理） */
    @Query("DELETE FROM thoughts WHERE id = :id")
    suspend fun deleteById(id: Long)
}

/** 图片附件 DAO（v0.3.1 §2） */
@Dao
interface MediaDao {
    /** 全部附件（想法 Tab 相册网格用，按时间倒序） */
    @Query("SELECT * FROM media ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaEntity>>

    /** 某条目的附件（日志/想法条目缩略图展示用） */
    @Query("SELECT * FROM media WHERE ownerType = :ownerType AND ownerId = :ownerId ORDER BY id ASC")
    suspend fun getByOwner(ownerType: String, ownerId: Long): List<MediaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MediaEntity): Long

    /** 删除某条目的全部附件记录（级联删除用，文件由 ViewModel 删） */
    @Query("DELETE FROM media WHERE ownerType = :ownerType AND ownerId = :ownerId")
    suspend fun deleteByOwner(ownerType: String, ownerId: Long)
}

/** 想法周报 DAO */
@Dao
interface WeeklyReportDao {
    @Query("SELECT * FROM weekly_reports ORDER BY weekStartDate DESC")
    fun observeAll(): Flow<List<WeeklyReportEntity>>

    /** 周报总数（v0.3 称号【先知】检查用） */
    @Query("SELECT COUNT(*) FROM weekly_reports")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WeeklyReportEntity)
}

/** 财富账户 DAO（v0.2 §5 余额制） */
@Dao
interface WealthAccountDao {
    @Query("SELECT * FROM wealth_accounts ORDER BY bucket ASC, id ASC")
    fun observeAll(): Flow<List<WealthAccountEntity>>

    @Query("SELECT * FROM wealth_accounts WHERE id = :id")
    suspend fun getById(id: Long): WealthAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WealthAccountEntity): Long

    @Update
    suspend fun update(entity: WealthAccountEntity)

    @Query("DELETE FROM wealth_accounts WHERE id = :id")
    suspend fun deleteById(id: Long)
}

/** 余额调整日志 DAO */
@Dao
interface WealthLogDao {
    @Query("SELECT * FROM wealth_logs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WealthLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WealthLogEntity): Long
}

/** 当前事项 DAO（v0.3 §4） */
@Dao
interface FocusItemDao {
    /** 全部事项：进行中在前（按 sortOrder），已完成在后（按完成时间倒序） */
    @Query("SELECT * FROM focus_items ORDER BY CASE WHEN status = 'active' THEN 0 ELSE 1 END, CASE WHEN status = 'active' THEN sortOrder ELSE -updatedAt END ASC")
    fun observeAll(): Flow<List<FocusItemEntity>>

    /** 进行中的事项（Widget 最多取 3 条） */
    @Query("SELECT * FROM focus_items WHERE status = 'active' ORDER BY sortOrder ASC")
    suspend fun getActive(): List<FocusItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FocusItemEntity): Long

    @Update
    suspend fun update(entity: FocusItemEntity)

    @Query("DELETE FROM focus_items WHERE id = :id")
    suspend fun deleteById(id: Long)
}

/** 称号 DAO（v0.3 §3） */
@Dao
interface TitleDao {
    @Query("SELECT * FROM titles ORDER BY rowid ASC")
    fun observeAll(): Flow<List<TitleEntity>>

    @Query("SELECT * FROM titles")
    suspend fun getAll(): List<TitleEntity>

    @Query("SELECT COUNT(*) FROM titles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TitleEntity>)

    @Update
    suspend fun update(entity: TitleEntity)
}

/** 稀缺性评估 DAO（v0.3 §1.3，单行 id=1） */
@Dao
interface ScarcityDao {
    @Query("SELECT * FROM scarcity_reports WHERE id = 1")
    fun observe(): Flow<ScarcityReportEntity?>

    @Query("SELECT * FROM scarcity_reports WHERE id = 1")
    suspend fun get(): ScarcityReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ScarcityReportEntity)
}
