-- 原子预留一次调研会话（或报告追问）额度：
-- 全部条件通过后才递增账号与 IP 的次数计数，任一维度超限均返回对应负数错误码且不修改任何计数。
--
-- KEYS[1] 账号当日会话/追问次数 Key
-- KEYS[2] IP 当日会话/追问次数 Key
-- KEYS[3] 账号当日已消耗大模型调用次数 Key
-- KEYS[4] IP 当日已消耗大模型调用次数 Key
-- KEYS[5] 全站当日已消耗 Token 总量 Key
--
-- ARGV[1] 账号次数上限
-- ARGV[2] IP 次数上限
-- ARGV[3] 账号大模型调用次数上限
-- ARGV[4] IP 大模型调用次数上限
-- ARGV[5] 本次操作需预留的大模型调用次数（session-model-call-cap 或 chat-model-call-cap）
-- ARGV[6] Key 过期时间（秒，默认 48 小时自动清理）
-- ARGV[7] 全站每日 Token 熔断上限

local function current_num(key)
    return tonumber(redis.call('GET', key) or '0')
end

local userLimit = tonumber(ARGV[1])
local ipLimit = tonumber(ARGV[2])
local userModelLimit = tonumber(ARGV[3])
local ipModelLimit = tonumber(ARGV[4])
local reserveCalls = tonumber(ARGV[5])
local ttlSeconds = tonumber(ARGV[6])
local globalTokenLimit = tonumber(ARGV[7])

if current_num(KEYS[5]) >= globalTokenLimit then
    return -5
end
if current_num(KEYS[1]) + 1 > userLimit then
    return -1
end
if current_num(KEYS[2]) + 1 > ipLimit then
    return -2
end
if current_num(KEYS[3]) + reserveCalls > userModelLimit then
    return -3
end
if current_num(KEYS[4]) + reserveCalls > ipModelLimit then
    return -4
end

redis.call('INCR', KEYS[1])
redis.call('EXPIRE', KEYS[1], ttlSeconds)
redis.call('INCR', KEYS[2])
redis.call('EXPIRE', KEYS[2], ttlSeconds)
return 1
