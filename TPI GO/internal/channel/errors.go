package channel

import "errors"

var (
	ErrDuplicateChannel = errors.New("channel name already exists")
	ErrChannelNotFound  = errors.New("channel not found")
)
