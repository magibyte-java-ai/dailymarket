-- Step 1 of the guest → customer merge (Redis Cluster safe: one key per script).
-- Claims the guest cart for one merge and returns its fields.
-- KEYS[1] = cart:{guestId}
-- ARGV[1] = customer cart id, ARGV[2] = now (epoch ms), ARGV[3] = claim timeout (ms)
-- Returns {} when there is nothing to merge or another merge holds a fresh claim; otherwise HGETALL (with the claim).
if redis.call('EXISTS', KEYS[1]) == 0 then return {} end
local claim = redis.call('HGET', KEYS[1], '__merge')
if claim then
  local at = tonumber(string.match(claim, '@(%d+)$')) or 0
  if tonumber(ARGV[2]) - at < tonumber(ARGV[3]) then return {} end
end
redis.call('HSET', KEYS[1], '__merge', ARGV[1] .. '@' .. ARGV[2])
return redis.call('HGETALL', KEYS[1])
