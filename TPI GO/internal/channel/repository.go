package channel

import (
	"strings"

	"gorm.io/gorm"
)

type Repository interface {
	ExistsByName(name string) (bool, error)
	Create(channel *Channel) error
	FindAll() ([]Channel, error)
}

type repository struct {
	db *gorm.DB
}

func NewRepository(db *gorm.DB) Repository {
	return &repository{db: db}
}

func (r *repository) ExistsByName(name string) (bool, error) {
	var count int64
	err := r.db.Model(&Channel{}).Where("LOWER(name) = ?", strings.ToLower(name)).Count(&count).Error
	return count > 0, err
}

func (r *repository) Create(channel *Channel) error {
	return r.db.Create(channel).Error
}

func (r *repository) FindAll() ([]Channel, error) {
	var channels []Channel
	err := r.db.Order("created_at asc").Find(&channels).Error
	return channels, err
}
