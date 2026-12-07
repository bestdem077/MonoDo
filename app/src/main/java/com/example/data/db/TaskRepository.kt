package com.example.data.db

import com.example.data.model.TaskEntity
import kotlinx.coroutines.flow.Flow

class TaskRepository(private val taskDao: TaskDao) {
    val allTasks: Flow<List<TaskEntity>> = taskDao.getAllTasks()
    val deletedTasks: Flow<List<TaskEntity>> = taskDao.getDeletedTasks()

    suspend fun getTaskById(id: Long): TaskEntity? = taskDao.getTaskById(id)

    suspend fun insertTask(task: TaskEntity): Long = taskDao.insertTask(task)

    suspend fun insertTasks(tasks: List<TaskEntity>) = taskDao.insertTasks(tasks)

    suspend fun updateTask(task: TaskEntity) = taskDao.updateTask(task)

    suspend fun softDeleteTask(id: Long, deletedAt: Long) = taskDao.softDeleteTask(id, deletedAt)

    suspend fun restoreTask(id: Long) = taskDao.restoreTask(id)

    suspend fun restoreAllDeletedTasks() = taskDao.restoreAllDeletedTasks()

    suspend fun purgeExpiredDeletedTasks(cutoffMillis: Long) = taskDao.purgeExpiredDeletedTasks(cutoffMillis)

    suspend fun emptyDeletedTasks() = taskDao.emptyDeletedTasks()

    suspend fun deleteTask(task: TaskEntity) = taskDao.deleteTask(task)

    suspend fun deleteById(id: Long) = taskDao.deleteById(id)

    suspend fun deleteAllTasks() = taskDao.deleteAllTasks()

    suspend fun getTaskCount(): Int = taskDao.getTaskCount()
}
